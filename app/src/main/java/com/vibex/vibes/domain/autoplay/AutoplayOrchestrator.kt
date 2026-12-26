package com.vibex.vibes.domain.autoplay

import android.util.Log
import com.vibex.vibes.data.db.EpisodeProgressDao
import com.vibex.vibes.data.db.EpisodeProgressEntity
import com.vibex.vibes.data.db.WatchHistoryDao
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.jacred.JacRedClient
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.settings.SettingsRepository
import com.vibex.vibes.data.settings.TorrServerMode
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrServerManager
import com.vibex.vibes.torrserver.TorrServerState
import com.vibex.vibes.torrserver.TorrentFileStat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlin.math.min

data class ExternalSubtitle(
    val label: String,
    val url: String,
    val lang: String
)

data class EpisodePlaylistItem(
    val season: Int,
    val episode: Int,
    val title: String,
    val fileId: Int,
    val path: String,
    val streamUrl: String,
    val stillUrl: String?,
    val externalSubtitles: List<ExternalSubtitle>
)

data class PlaybackSession(
    val mediaKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String,
    val rating: Double,
    val torrentHash: String,
    val torrentTitle: String,
    val torrentLink: String,
    val torrentDetails: String?,
    val fileId: Int,
    val filePath: String,
    val streamUrl: String,
    val statUrl: String,
    val externalSubtitles: List<ExternalSubtitle>,
    val ffprobe: List<FfStream>?,
    val startPositionMs: Long,
    val season: Int = 0,
    val episode: Int = 0,
    val episodeTitle: String = "",
    val playlist: List<EpisodePlaylistItem> = emptyList(),
    val note: String? = null,
    val tmdbDetails: TmdbDetails? = null,
    val fromManualPicker: Boolean = false,
    val triedTorrentKeys: Set<String> = emptySet(),
    val preferredRelease: ReleasePreference? = null
)

sealed interface LaunchState {
    data object Idle : LaunchState
    data object StartingServer : LaunchState
    data object SearchingReleases : LaunchState
    data class ConnectingTorrent(val title: String, val statusMessage: String? = null) : LaunchState
    data class Buffering(
        val title: String,
        val progress: Float,
        val speedMbps: Double,
        val activePeers: Int,
        val totalPeers: Int
    ) : LaunchState
    data class Ready(val session: PlaybackSession) : LaunchState
    data class FallbackManual(val reason: String, val cachedResults: List<JacRedResult>) : LaunchState
}

class AutoplayOrchestrator(
    private val jacRedClient: JacRedClient,
    private val torrServerManager: TorrServerManager,
    private val torrServerClient: TorrServerClient,
    private val tmdbClient: TmdbClient,
    private val historyDao: WatchHistoryDao,
    private val episodeProgressDao: EpisodeProgressDao,
    private val settingsRepository: SettingsRepository
) {
    private data class CandidateSource(
        val title: String,
        val link: String,
        val details: String?,
        val ffprobe: List<FfStream>?,
        val note: String? = null,
        val fromHistory: Boolean = false,
        val fallbackHash: String? = null,
        val preferredFileId: Int = 0,
        val preferredFilePath: String? = null
    )

    fun launchAutoplay(
        details: TmdbDetails,
        season: Int = 0,
        episode: Int = 0,
        episodeTitle: String = "",
        restartFromBeginning: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
        skipHistory: Boolean = false,
        preferredRelease: ReleasePreference? = null,
        overrideStartPositionMs: Long? = null
    ): Flow<LaunchState> = flow {
        var activeHash = ""
        val cachedResults = mutableListOf<JacRedResult>()
        try {
            emit(LaunchState.StartingServer)
            if (!torrServerManager.ensureReady()) {
                val msg = if (torrServerManager.isExternalMode()) {
                    val detail = (torrServerManager.state.value as? TorrServerState.Error)?.message
                    if (!detail.isNullOrBlank()) {
                        "Не удалось подключиться к внешнему TorrServer: $detail"
                    } else {
                        "Не удалось подключиться к внешнему TorrServer"
                    }
                } else {
                    "Не удалось запустить встроенный TorrServer"
                }
                emit(LaunchState.FallbackManual(msg, emptyList()))
                return@flow
            }

            val settings = settingsRepository.current()
            val history = historyDao.getByKey(details.mediaKey)
            val isSerial = details.isTv
            val skipKeys = extraSkipKeys.toMutableSet()
            val skipHashes = skipKeys.mapNotNull(AutoplayRanker::extractInfoHash).toSet()

            // 1. Try saved torrent from history first (always trust user-picked release for same episode/movie)
            val savedHash = history?.lastTorrentHash
            val savedLink = history?.lastTorrentLink?.takeIf { it.isNotBlank() }
                ?: savedHash?.takeIf { it.isNotBlank() }?.let { "magnet:?xt=urn:btih:$it" }
            val savedTitle = history?.lastTorrentTitle?.takeIf { it.isNotBlank() }
                ?: if (!savedLink.isNullOrBlank()) details.displayTitle else null
            val savedSkipped = savedLink != null && (
                AutoplayRanker.isSkipped(savedLink, skipKeys, skipHashes) ||
                    (!savedHash.isNullOrBlank() && AutoplayRanker.isSkipped(savedHash, skipKeys, skipHashes))
                )
            if (!skipHistory && !savedSkipped && !savedLink.isNullOrBlank() && !savedTitle.isNullOrBlank() && history != null) {
                val savedAnalyzed = AutoplayRanker.analyze(JacRedResult(title = savedTitle, magnetUri = savedLink))
                val matchesCurrentSettings = AutoplayRanker.matchesSettings(savedAnalyzed, settings.maxQuality, settings.hdrEnabled)
                val isSameEpisodeResume = !isSerial || (season == history.lastSeason && episode == history.lastEpisode)
                val covers = if (isSameEpisodeResume) {
                    true
                } else {
                    val parsed = savedAnalyzed.coverage
                    (parsed.isNullOrEmpty() && season == history.lastSeason) ||
                        AutoplayRanker.covers(parsed, season, episode) != CoverageResult.NO
                }
                if (matchesCurrentSettings && covers) {
                    val src = CandidateSource(
                        title = savedTitle,
                        link = savedLink,
                        details = history.lastTorrentDetails,
                        ffprobe = null,
                        fromHistory = true,
                        fallbackHash = savedHash,
                        preferredFileId = if (isSameEpisodeResume) history.lastFileId else 0,
                        preferredFilePath = if (isSameEpisodeResume) history.lastFilePath else null
                    )
                    val session = tryOpenSource(
                        details = details,
                        source = src,
                        season = season,
                        episode = episode,
                        episodeTitle = episodeTitle,
                        restartFromBeginning = restartFromBeginning,
                        onHash = { activeHash = it },
                        onEmit = { emit(it) },
                        overrideStartPositionMs = overrideStartPositionMs
                    )
                    if (session != null) {
                        val enriched = session.copy(
                            tmdbDetails = details,
                            fromManualPicker = false,
                            triedTorrentKeys = (skipKeys + session.torrentLink + session.torrentHash)
                                .filter { it.isNotBlank() }
                                .toSet(),
                            preferredRelease = preferredRelease
                        )
                        persistLaunchHistory(details, enriched)
                        pruneIfEmbedded(enriched.torrentHash)
                        emit(LaunchState.Ready(enriched))
                        return@flow
                    }
                    skipKeys.add(savedLink)
                    if (!savedHash.isNullOrBlank()) skipKeys.add(savedHash)
                    if (activeHash.isNotEmpty()) {
                        torrServerClient.dropTorrent(activeHash)
                        activeHash = ""
                    }
                }
            }

            // 2. Search JacRed & rank releases (CAM/TS releases are NEVER allowed)
            emit(LaunchState.SearchingReleases)
            val yearInt = details.year.toIntOrNull() ?: 0
            val results = jacRedClient.search(
                title = details.displayTitle,
                originalTitle = details.displayOriginalTitle,
                year = yearInt,
                isSerial = isSerial
            )
            val analyzed = results
                .map(AutoplayRanker::analyze)
                .filter { AutoplayRanker.matchesSettings(it, settings.maxQuality, settings.hdrEnabled) }
            val cleanResults = analyzed.map { it.item }
            cachedResults.addAll(cleanResults)

            if (cleanResults.isEmpty()) {
                emit(LaunchState.FallbackManual("Подходящие раздачи не найдены", emptyList()))
                return@flow
            }

            val seasonCounts = details.seasons
                .filter { it.seasonNumber > 0 }
                .associate { it.seasonNumber to it.episodeCount }

            val rankCtx = RankContext(
                isSerial = isSerial,
                originalLanguage = details.originalLanguage,
                runtimeMinutes = details.avgRuntimeMinutes,
                seasonEpisodeCounts = seasonCounts,
                targetSeason = season,
                targetEpisode = episode,
                maxQuality = settings.maxQuality,
                hdrAllowed = settings.hdrEnabled,
                preferDetailsUrl = history?.lastTorrentDetails,
                preferTitle = history?.lastTorrentTitle,
                skipKeys = skipKeys,
                sizePreset = settings.torrentSizePreset,
                audioPreference = settings.audioPreference
            )

            val ranked = if (preferredRelease != null) {
                val similar = AutoplayRanker.rankSimilar(
                    analyzedReleases = analyzed,
                    reference = preferredRelease,
                    ctx = rankCtx,
                    limit = AutoplayRanker.MAX_ATTEMPTS
                )
                if (similar.size >= AutoplayRanker.MAX_ATTEMPTS) {
                    similar
                } else {
                    val usedKeys = similar.map { it.release.key }.toSet()
                    val extra = AutoplayRanker.rankAnalyzed(
                        analyzedReleases = analyzed,
                        ctx = rankCtx,
                        limit = AutoplayRanker.MAX_ATTEMPTS
                    ).filter { it.release.key !in usedKeys }
                    (similar + extra).take(AutoplayRanker.MAX_ATTEMPTS)
                }
            } else {
                AutoplayRanker.rankAnalyzed(
                    analyzedReleases = analyzed,
                    ctx = rankCtx
                )
            }

            if (ranked.isEmpty()) {
                emit(LaunchState.FallbackManual("Цифровые раздачи пока не найдены", cachedResults))
                return@flow
            }

            for (attempt in ranked) {
                currentCoroutineContext().ensureActive()
                val link = attempt.release.item.resolvedLink ?: continue
                val src = CandidateSource(
                    title = attempt.release.title,
                    link = link,
                    details = attempt.release.item.details,
                    ffprobe = attempt.release.item.ffprobe,
                    note = attempt.note.takeIf { it.isNotBlank() }
                )
                val session = tryOpenSource(
                    details = details,
                    source = src,
                    season = season,
                    episode = episode,
                    episodeTitle = episodeTitle,
                    restartFromBeginning = restartFromBeginning,
                    onHash = { activeHash = it },
                    onEmit = { emit(it) },
                    overrideStartPositionMs = overrideStartPositionMs
                )
                if (session != null) {
                    val enriched = session.copy(
                        tmdbDetails = details,
                        fromManualPicker = false,
                        triedTorrentKeys = (skipKeys + attempt.release.key + session.torrentLink + session.torrentHash)
                            .filter { it.isNotBlank() }
                            .toSet(),
                        preferredRelease = preferredRelease
                    )
                    persistLaunchHistory(details, enriched)
                    pruneIfEmbedded(enriched.torrentHash)
                    emit(LaunchState.Ready(enriched))
                    return@flow
                }
                skipKeys.add(attempt.release.key)
                if (activeHash.isNotEmpty()) {
                    torrServerClient.dropTorrent(activeHash)
                    activeHash = ""
                }
            }

            emit(LaunchState.FallbackManual("Не удалось подключиться к раздачам", cachedResults))
        } catch (ce: CancellationException) {
            if (activeHash.isNotEmpty()) {
                runCatching { torrServerClient.dropTorrent(activeHash) }
            }
            throw ce
        }
    }

    fun launchSelectedTorrent(
        details: TmdbDetails,
        selected: JacRedResult,
        allPickerResults: List<JacRedResult>,
        season: Int = 0,
        episode: Int = 0,
        episodeTitle: String = "",
        preAnalyzedPool: List<AnalyzedRelease>? = null
    ): Flow<LaunchState> = flow {
        var activeHash = ""
        val skipKeys = mutableSetOf<String>()
        try {
            emit(LaunchState.StartingServer)
            if (!torrServerManager.ensureReady()) {
                val msg = if (torrServerManager.isExternalMode()) {
                    val detail = (torrServerManager.state.value as? TorrServerState.Error)?.message
                    if (!detail.isNullOrBlank()) {
                        "Не удалось подключиться к внешнему TorrServer: $detail"
                    } else {
                        "Не удалось подключиться к внешнему TorrServer"
                    }
                } else {
                    "Не удалось запустить встроенный TorrServer"
                }
                emit(LaunchState.FallbackManual(msg, allPickerResults))
                return@flow
            }

            val selectedLink = selected.resolvedLink
            if (selectedLink.isNullOrBlank()) {
                emit(LaunchState.FallbackManual("Некорректная ссылка на раздачу", allPickerResults))
                return@flow
            }

            val settings = settingsRepository.current()
            val reference = AutoplayRanker.preferenceFrom(selected, details.originalLanguage)
            var firstFailReason: String? = null

            // 1. Always try the user-selected release first
            val selectedSource = CandidateSource(
                title = selected.title,
                link = selectedLink,
                details = selected.details,
                ffprobe = selected.ffprobe
            )
            val directSession = tryOpenSource(
                details = details,
                source = selectedSource,
                season = season,
                episode = episode,
                episodeTitle = episodeTitle,
                restartFromBeginning = false,
                onHash = { activeHash = it },
                onEmit = { emit(it) },
                onFailReason = { if (firstFailReason == null) firstFailReason = it }
            )
            if (directSession != null) {
                val enriched = directSession.copy(
                    tmdbDetails = details,
                    fromManualPicker = true,
                    preferredRelease = reference,
                    triedTorrentKeys = setOf(selected.uniqueKey, selectedLink, directSession.torrentHash)
                        .filter { it.isNotBlank() }
                        .toSet()
                )
                persistLaunchHistory(details, enriched)
                pruneIfEmbedded(enriched.torrentHash)
                emit(LaunchState.Ready(enriched))
                return@flow
            }

            // Failed — clean up and fall back to similar releases without returning to picker
            skipKeys.add(selected.uniqueKey)
            skipKeys.add(selectedLink)
            if (activeHash.isNotEmpty()) {
                skipKeys.add(activeHash)
                torrServerClient.dropTorrent(activeHash)
                activeHash = ""
            }

            val analyzedPool = if (!preAnalyzedPool.isNullOrEmpty() && preAnalyzedPool.any { it.key != selected.uniqueKey }) {
                preAnalyzedPool.filter { AutoplayRanker.matchesSettings(it, settings.maxQuality, settings.hdrEnabled) }
            } else {
                val pool = if (allPickerResults.any { it.uniqueKey != selected.uniqueKey }) {
                    allPickerResults
                } else {
                    emit(LaunchState.SearchingReleases)
                    jacRedClient.search(
                        title = details.displayTitle,
                        originalTitle = details.displayOriginalTitle,
                        year = details.year.toIntOrNull() ?: 0,
                        isSerial = details.isTv
                    )
                }
                pool
                    .map(AutoplayRanker::analyze)
                    .filter { AutoplayRanker.matchesSettings(it, settings.maxQuality, settings.hdrEnabled) }
            }

            val seasonCounts = details.seasons
                .filter { it.seasonNumber > 0 }
                .associate { it.seasonNumber to it.episodeCount }

            val rankCtx = RankContext(
                isSerial = details.isTv,
                originalLanguage = details.originalLanguage,
                runtimeMinutes = details.avgRuntimeMinutes,
                seasonEpisodeCounts = seasonCounts,
                targetSeason = season,
                targetEpisode = episode,
                maxQuality = settings.maxQuality,
                hdrAllowed = settings.hdrEnabled,
                skipKeys = skipKeys,
                sizePreset = settings.torrentSizePreset,
                audioPreference = settings.audioPreference
            )

            val similar = AutoplayRanker.rankSimilar(
                analyzedReleases = analyzedPool,
                reference = reference,
                ctx = rankCtx,
                limit = 3
            )
            val candidates = if (similar.size >= 3) {
                similar
            } else {
                val usedKeys = similar.map { it.release.key }.toSet()
                val extra = AutoplayRanker.rankAnalyzed(
                    analyzedReleases = analyzedPool,
                    ctx = rankCtx,
                    limit = 3
                ).filter { it.release.key !in usedKeys }
                (similar + extra).take(3)
            }

            val reasonPrefix = firstFailReason ?: "Раздача не отвечает"
            for (attempt in candidates) {
                currentCoroutineContext().ensureActive()
                val link = attempt.release.item.resolvedLink ?: continue
                val src = CandidateSource(
                    title = attempt.release.title,
                    link = link,
                    details = attempt.release.item.details,
                    ffprobe = attempt.release.item.ffprobe,
                    note = "Запущена похожая раздача"
                )
                val fallbackSession = tryOpenSource(
                    details = details,
                    source = src,
                    season = season,
                    episode = episode,
                    episodeTitle = episodeTitle,
                    restartFromBeginning = false,
                    onHash = { activeHash = it },
                    onEmit = { emit(it) },
                    connectStatusMessage = "$reasonPrefix — пробуем похожую…"
                )
                if (fallbackSession != null) {
                    val enriched = fallbackSession.copy(
                        tmdbDetails = details,
                        fromManualPicker = true,
                        preferredRelease = reference,
                        note = "Запущена похожая раздача",
                        triedTorrentKeys = (skipKeys + attempt.release.key + link + fallbackSession.torrentHash)
                            .filter { it.isNotBlank() }
                            .toSet()
                    )
                    persistLaunchHistory(details, enriched)
                    pruneIfEmbedded(enriched.torrentHash)
                    emit(LaunchState.Ready(enriched))
                    return@flow
                }
                skipKeys.add(attempt.release.key)
                skipKeys.add(link)
                if (activeHash.isNotEmpty()) {
                    skipKeys.add(activeHash)
                    torrServerClient.dropTorrent(activeHash)
                    activeHash = ""
                }
            }

            emit(LaunchState.FallbackManual(firstFailReason ?: "Не удалось запустить раздачу", allPickerResults))
        } catch (ce: CancellationException) {
            if (activeHash.isNotEmpty()) {
                runCatching { torrServerClient.dropTorrent(activeHash) }
            }
            throw ce
        }
    }

    private suspend fun pruneIfEmbedded(keepHash: String) {
        if (settingsRepository.current().torrServerMode == TorrServerMode.EMBEDDED) {
            runCatching { torrServerClient.pruneOldTorrents(keepHash = keepHash, maxKeep = 8) }
        }
    }

    private suspend fun tryOpenSource(
        details: TmdbDetails,
        source: CandidateSource,
        season: Int,
        episode: Int,
        episodeTitle: String,
        restartFromBeginning: Boolean,
        onHash: (String) -> Unit,
        onEmit: suspend (LaunchState) -> Unit,
        overrideStartPositionMs: Long? = null,
        onFailReason: ((String) -> Unit)? = null,
        connectStatusMessage: String? = null
    ): PlaybackSession? {
        onEmit(LaunchState.ConnectingTorrent(source.title, connectStatusMessage))
        val posterUrl = tmdbClient.imageUrl(details.posterPath, "w342").orEmpty()
        var added = torrServerClient.addTorrent(
            link = source.link,
            title = source.title,
            poster = posterUrl,
            category = details.mediaType
        )
        if (added == null && !source.fallbackHash.isNullOrBlank()) {
            val hashMagnet = "magnet:?xt=urn:btih:${source.fallbackHash}"
            if (hashMagnet != source.link) {
                added = torrServerClient.addTorrent(
                    link = hashMagnet,
                    title = source.title,
                    poster = posterUrl,
                    category = details.mediaType
                )
            }
        }
        if (added == null) {
            runCatching { Log.w(TAG, "addTorrent returned null for '${source.title}'") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }
        val hash = added.hash.takeIf { it.isNotBlank() } ?: run {
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }
        onHash(hash)
        runCatching { Log.i(TAG, "addTorrent ok: hash=$hash initialFiles=${added.fileStats.size} title='${source.title}'") }

        // Poll for file_stats: fast 300ms for first 3s, then 700ms (~25s total)
        var files: List<TorrentFileStat> = added.fileStats
        if (files.isEmpty()) {
            repeat(42) { attempt ->
                currentCoroutineContext().ensureActive()
                delay(if (attempt < 10) 300L else 700L)
                val status = torrServerClient.getTorrent(hash)
                if (status != null) {
                    if (status.fileStats.isNotEmpty()) {
                        files = status.fileStats
                        return@repeat
                    }
                    if (status.activePeers > 0 || status.totalPeers > 0) {
                        onEmit(
                            LaunchState.ConnectingTorrent(
                                "${source.title}\nПиры: ${status.activePeers}/${status.totalPeers}",
                                connectStatusMessage
                            )
                        )
                    }
                }
            }
        }
        if (files.isEmpty()) {
            runCatching { Log.w(TAG, "No file_stats received for hash=$hash within 25s") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }

        val preferredMatch = source.preferredFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            files.firstOrNull { it.path == path }
        } ?: source.preferredFileId.takeIf { it > 0 }?.let { fid ->
            files.firstOrNull { it.id == fid }
        }
        val target = preferredMatch ?: if (details.isTv) {
            EpisodeFileMatcher.selectEpisodeFile(files, season, episode) ?: run {
                runCatching { Log.w(TAG, "Episode not matched in hash=$hash (files=${files.size}, S${season}E${episode})") }
                onFailReason?.invoke("В выбранной раздаче не найдена S%02dE%02d".format(season, episode))
                return null
            }
        } else {
            val movieMatch = EpisodeFileMatcher.selectMovieFileForDetails(
                files = files,
                title = details.displayTitle,
                originalTitle = details.displayOriginalTitle,
                year = details.year
            )
            if (movieMatch == null || !movieMatch.confident) {
                runCatching { Log.w(TAG, "Movie not confidently matched in hash=$hash (files=${files.size}, '${details.displayTitle}')") }
                onFailReason?.invoke("В выбранной раздаче не найден нужный фильм")
                return null
            }
            movieMatch.file
        }
        runCatching { Log.i(TAG, "Matched target file id=${target.id} path='${target.path}' (${files.size} files)") }

        val preloadUrl = torrServerClient.preloadUrl(target.path, hash, target.id)
        val statUrl = torrServerClient.statUrl(target.path, hash, target.id)
        val playUrl = torrServerClient.playUrl(target.path, hash, target.id)

        val (buffered, playlist) = coroutineScope {
            val playlistDeferred = async {
                buildPlaylist(details, files, hash, fallbackSeason = season.coerceAtLeast(1))
            }
            val ok = preloadTorrent(hash, source.title, preloadUrl, statUrl, onEmit)
            if (!ok) {
                playlistDeferred.cancel()
                return@coroutineScope false to emptyList()
            }
            true to playlistDeferred.await()
        }
        if (!buffered) {
            runCatching { Log.w(TAG, "preloadTorrent timed out for hash=$hash") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }

        val extSubs = EpisodeFileMatcher.findExternalSubtitles(
            files = files,
            targetVideo = target,
            isSerial = details.isTv,
            targetSeason = season,
            targetEpisode = episode
        ).map { sf ->
            val label = EpisodeFileMatcher.subtitleLabel(sf.path)
            ExternalSubtitle(
                label = label,
                url = torrServerClient.playUrl(sf.path, hash, sf.id),
                lang = TrackSelector.detectLang(null, label)
            )
        }

        val startPos = overrideStartPositionMs?.coerceAtLeast(0L)
            ?: resolveStartPosition(details, season, episode, restartFromBeginning)
        val resolvedEpTitle = episodeTitle.ifBlank {
            playlist.firstOrNull { it.season == season && it.episode == episode }?.title.orEmpty()
        }

        return PlaybackSession(
            mediaKey = details.mediaKey,
            tmdbId = details.id,
            mediaType = details.mediaType,
            title = details.displayTitle,
            originalTitle = details.displayOriginalTitle,
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            year = details.year,
            rating = details.voteAverage,
            torrentHash = hash,
            torrentTitle = source.title,
            torrentLink = source.link,
            torrentDetails = source.details,
            fileId = target.id,
            filePath = target.path,
            streamUrl = playUrl,
            statUrl = statUrl,
            externalSubtitles = extSubs,
            ffprobe = source.ffprobe,
            startPositionMs = startPos,
            season = season,
            episode = episode,
            episodeTitle = resolvedEpTitle,
            playlist = playlist,
            note = source.note
        )
    }

    private suspend fun preloadTorrent(
        hash: String,
        title: String,
        preloadUrl: String,
        statUrl: String,
        onEmit: suspend (LaunchState) -> Unit
    ): Boolean = coroutineScope {
        val initialStatus = torrServerClient.fetchStat(statUrl) ?: torrServerClient.getTorrent(hash)
        if (initialStatus != null && isPreloadSatisfied(initialStatus.preloadedBytes, initialStatus.preloadSize)) {
            runCatching {
                Log.i(TAG, "Preload satisfied immediately for hash=$hash (pb=${initialStatus.preloadedBytes}, ps=${initialStatus.preloadSize})")
            }
            return@coroutineScope true
        }
        // If stat wasn't available yet and TorrServer has PreloadCache == 0, don't block playback forever
        if (initialStatus == null) {
            runCatching { Log.i(TAG, "No initial stat for hash=$hash, checking preload asynchronously") }
        }

        val preloadJob = launch {
            torrServerClient.triggerPreload(preloadUrl)
        }

        try {
            var lastBytes = initialStatus?.preloadedBytes ?: 0L
            var lastChange = System.currentTimeMillis()
            val stallTimeoutMs = 25_000L

            while (true) {
                currentCoroutineContext().ensureActive()
                val status = torrServerClient.fetchStat(statUrl) ?: torrServerClient.getTorrent(hash)
                if (status != null) {
                    val pb = status.preloadedBytes
                    val ps = status.preloadSize
                    if (isPreloadSatisfied(pb, ps)) {
                        runCatching { Log.i(TAG, "Preload ready for hash=$hash (pb=$pb, ps=$ps)") }
                        return@coroutineScope true
                    }
                    val pct = if (ps > 0L) min(1f, pb.toFloat() / ps.toFloat()) else 0f
                    if (pb > lastBytes) {
                        lastBytes = pb
                        lastChange = System.currentTimeMillis()
                    }
                    val speedMbps = status.downloadSpeed * 8.0 / 1_000_000.0
                    onEmit(
                        LaunchState.Buffering(
                            title = title,
                            progress = pct,
                            speedMbps = speedMbps,
                            activePeers = status.activePeers,
                            totalPeers = status.totalPeers
                        )
                    )
                }

                if (preloadJob.isCompleted) {
                    runCatching { Log.i(TAG, "Preload request completed for hash=$hash — launching stream") }
                    return@coroutineScope true
                }

                if (System.currentTimeMillis() - lastChange > stallTimeoutMs) {
                    return@coroutineScope false
                }
                delay(700)
            }
            @Suppress("UNREACHABLE_CODE")
            false
        } finally {
            preloadJob.cancel()
        }
    }

    companion object {
        private const val TAG = "AutoplayOrchestrator"
        private const val MIN_PRELOAD_READY_BYTES = 8L * 1024L * 1024L
        private val RE_DOT_UNDERSCORE = Regex("[._]+")

        internal fun isPreloadSatisfied(preloadedBytes: Long, preloadSize: Long): Boolean {
            if (preloadSize <= 0L) return true
            if (preloadedBytes >= MIN_PRELOAD_READY_BYTES) return true
            return preloadedBytes.toFloat() / preloadSize.toFloat() >= 0.90f
        }
    }

    private suspend fun resolveStartPosition(
        details: TmdbDetails,
        season: Int,
        episode: Int,
        restart: Boolean
    ): Long {
        if (restart) return 0L
        return if (details.isTv) {
            val ep: EpisodeProgressEntity? = episodeProgressDao.getEpisode(details.mediaKey, season, episode)
            if (ep != null && ep.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) {
                ep.positionMs
            } else {
                val h = historyDao.getByKey(details.mediaKey)
                if (h != null && h.lastSeason == season && h.lastEpisode == episode && h.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) {
                    h.positionMs
                } else 0L
            }
        } else {
            val h = historyDao.getByKey(details.mediaKey)
            if (h != null && h.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) h.positionMs else 0L
        }
    }

    private suspend fun buildPlaylist(
        details: TmdbDetails,
        files: List<TorrentFileStat>,
        hash: String,
        fallbackSeason: Int = 1
    ): List<EpisodePlaylistItem> {
        if (!details.isTv) return emptyList()
        val videos = EpisodeFileMatcher.videoFiles(files)
        val parsedVideos = videos.mapIndexed { idx, vf ->
            vf to (EpisodeFileMatcher.parseEpisodeFromPath(vf.path, fallbackSeason = fallbackSeason)
                ?: ParsedEpisode(fallbackSeason, idx + 1))
        }
        val distinctSeasons = parsedVideos.map { it.second.season }.distinct()
        val proxyUrl = settingsRepository.current().tmdbProxyUrl
        val seasonsData = coroutineScope {
            distinctSeasons.map { seasonNum ->
                async {
                    val sd = tmdbClient.seasonDetails(details.id, seasonNum)
                    seasonNum to sd?.episodes?.associate {
                        it.episodeNumber to (it.name to it.stillPath?.let { p ->
                            tmdbClient.imageUrlSync(p, "w500", proxyUrl)
                        })
                    }.orEmpty()
                }
            }.awaitAll().toMap()
        }

        val subIndex = EpisodeFileMatcher.buildSubtitleIndex(files, fallbackSeason = fallbackSeason)
        return parsedVideos.map { (vf, parsed) ->
            val seasonMap = seasonsData[parsed.season].orEmpty()
            val meta = seasonMap[parsed.episode]
            val fallbackTitle = EpisodeFileMatcher.baseName(vf.path)
                .replace(RE_DOT_UNDERSCORE, " ")
                .trim()
                .ifBlank { "Серия ${parsed.episode}" }
            val extSubs = subIndex.matchForEpisode(
                targetVideo = vf,
                season = parsed.season,
                episode = parsed.episode
            ).map { sf ->
                val label = EpisodeFileMatcher.subtitleLabel(sf.path)
                ExternalSubtitle(
                    label = label,
                    url = torrServerClient.playUrl(sf.path, hash, sf.id),
                    lang = TrackSelector.detectLang(null, label)
                )
            }
            val item = EpisodePlaylistItem(
                season = parsed.season,
                episode = parsed.episode,
                title = meta?.first?.ifBlank { fallbackTitle } ?: fallbackTitle,
                fileId = vf.id,
                path = vf.path,
                streamUrl = torrServerClient.playUrl(vf.path, hash, vf.id),
                stillUrl = meta?.second,
                externalSubtitles = extSubs
            )
            item to EpisodeFileMatcher.naturalKey(vf.path).lowercase()
        }.sortedWith(compareBy({ it.first.season }, { it.first.episode }, { it.second }))
            .map { it.first }
    }

    private suspend fun persistLaunchHistory(details: TmdbDetails, session: PlaybackSession) {
        historyDao.upsertLaunchInfo(
            WatchHistoryEntity(
                mediaKey = details.mediaKey,
                tmdbId = details.id,
                mediaType = details.mediaType,
                title = details.displayTitle,
                originalTitle = details.displayOriginalTitle,
                posterPath = details.posterPath,
                backdropPath = details.backdropPath,
                year = details.year,
                rating = details.voteAverage,
                lastSeason = session.season,
                lastEpisode = session.episode,
                episodeTitle = session.episodeTitle,
                lastTorrentTitle = session.torrentTitle,
                lastTorrentLink = session.torrentLink,
                lastTorrentDetails = session.torrentDetails,
                lastTorrentHash = session.torrentHash,
                lastFileId = session.fileId,
                lastFilePath = session.filePath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
