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
    val note: String? = null
)

sealed interface LaunchState {
    data object Idle : LaunchState
    data object StartingServer : LaunchState
    data object SearchingReleases : LaunchState
    data class ConnectingTorrent(val title: String) : LaunchState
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
        restartFromBeginning: Boolean = false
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
            val skipKeys = mutableSetOf<String>()

            // 1. Try saved torrent from history first (always trust user-picked release for same episode/movie)
            val savedHash = history?.lastTorrentHash
            val savedLink = history?.lastTorrentLink?.takeIf { it.isNotBlank() }
                ?: savedHash?.takeIf { it.isNotBlank() }?.let { "magnet:?xt=urn:btih:$it" }
            val savedTitle = history?.lastTorrentTitle?.takeIf { it.isNotBlank() }
                ?: if (!savedLink.isNullOrBlank()) details.displayTitle else null
            if (!savedLink.isNullOrBlank() && !savedTitle.isNullOrBlank() && history != null) {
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
                        onEmit = { emit(it) }
                    )
                    if (session != null) {
                        persistLaunchHistory(details, session)
                        pruneIfEmbedded(session.torrentHash)
                        emit(LaunchState.Ready(session))
                        return@flow
                    }
                    skipKeys.add(savedLink)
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

            val ranked = AutoplayRanker.rankAnalyzed(
                analyzedReleases = analyzed,
                ctx = RankContext(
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
            )

            if (ranked.isEmpty()) {
                emit(LaunchState.FallbackManual("Цифровые раздачи пока не найдены", emptyList()))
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
                    onEmit = { emit(it) }
                )
                if (session != null) {
                    persistLaunchHistory(details, session)
                    pruneIfEmbedded(session.torrentHash)
                    emit(LaunchState.Ready(session))
                    return@flow
                }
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

    fun launchManualFile(
        details: TmdbDetails,
        torrentTitle: String,
        torrentLink: String,
        torrentDetails: String?,
        torrentHash: String,
        files: List<TorrentFileStat>,
        selectedFile: TorrentFileStat,
        ffprobe: List<FfStream>? = null,
        season: Int = 0,
        episode: Int = 0,
        episodeTitle: String = ""
    ): Flow<LaunchState> = flow {
        emit(LaunchState.StartingServer)
        if (!torrServerManager.ensureReady()) {
            emit(LaunchState.FallbackManual("Не удалось запустить встроенный TorrServer", emptyList()))
            return@flow
        }

        val extSubs = EpisodeFileMatcher.findExternalSubtitles(
            files = files,
            targetVideo = selectedFile,
            isSerial = details.isTv,
            targetSeason = season,
            targetEpisode = episode
        ).map { sf ->
            val label = EpisodeFileMatcher.subtitleLabel(sf.path)
            ExternalSubtitle(
                label = label,
                url = torrServerClient.playUrl(sf.path, torrentHash, sf.id),
                lang = TrackSelector.detectLang(null, label)
            )
        }

        val preloadUrl = torrServerClient.preloadUrl(selectedFile.path, torrentHash, selectedFile.id)
        val statUrl = torrServerClient.statUrl(selectedFile.path, torrentHash, selectedFile.id)
        val playUrl = torrServerClient.playUrl(selectedFile.path, torrentHash, selectedFile.id)

        val (ok, playlist) = coroutineScope {
            val playlistDeferred = async {
                buildPlaylist(details, files, torrentHash, fallbackSeason = season.coerceAtLeast(1))
            }
            val preloaded = preloadTorrent(torrentHash, torrentTitle, preloadUrl, statUrl) { emit(it) }
            if (!preloaded) {
                playlistDeferred.cancel()
                return@coroutineScope false to emptyList()
            }
            true to playlistDeferred.await()
        }
        if (!ok) {
            emit(LaunchState.FallbackManual("Таймаут буферизации раздачи", emptyList()))
            return@flow
        }

        val startPos = resolveStartPosition(details, season, episode, restart = false)
        val session = PlaybackSession(
            mediaKey = details.mediaKey,
            tmdbId = details.id,
            mediaType = details.mediaType,
            title = details.displayTitle,
            originalTitle = details.displayOriginalTitle,
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            year = details.year,
            rating = details.voteAverage,
            torrentHash = torrentHash,
            torrentTitle = torrentTitle,
            torrentLink = torrentLink,
            torrentDetails = torrentDetails,
            fileId = selectedFile.id,
            filePath = selectedFile.path,
            streamUrl = playUrl,
            statUrl = statUrl,
            externalSubtitles = extSubs,
            ffprobe = ffprobe,
            startPositionMs = startPos,
            season = season,
            episode = episode,
            episodeTitle = episodeTitle,
            playlist = playlist
        )
        persistLaunchHistory(details, session)
        pruneIfEmbedded(session.torrentHash)
        emit(LaunchState.Ready(session))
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
        onEmit: suspend (LaunchState) -> Unit
    ): PlaybackSession? {
        onEmit(LaunchState.ConnectingTorrent(source.title))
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
            return null
        }
        val hash = added.hash.takeIf { it.isNotBlank() } ?: return null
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
                                "${source.title}\nПиры: ${status.activePeers}/${status.totalPeers}"
                            )
                        )
                    }
                }
            }
        }
        if (files.isEmpty()) {
            runCatching { Log.w(TAG, "No file_stats received for hash=$hash within 25s") }
            return null
        }

        val preferredMatch = source.preferredFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            files.firstOrNull { it.path == path }
        } ?: source.preferredFileId.takeIf { it > 0 }?.let { fid ->
            files.firstOrNull { it.id == fid }
        }
        val target = preferredMatch ?: if (details.isTv) {
            EpisodeFileMatcher.selectEpisodeFile(files, season, episode)
        } else {
            EpisodeFileMatcher.selectMainMovieFile(files)
                ?: EpisodeFileMatcher.videoFiles(files).maxByOrNull { it.length }
        } ?: run {
            runCatching { Log.w(TAG, "Target file not matched in hash=$hash (files=${files.size}, S${season}E${episode})") }
            return null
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

        val startPos = resolveStartPosition(details, season, episode, restartFromBeginning)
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
        val seasonsData = coroutineScope {
            distinctSeasons.map { seasonNum ->
                async {
                    val sd = tmdbClient.seasonDetails(details.id, seasonNum)
                    seasonNum to sd?.episodes?.associate {
                        it.episodeNumber to (it.name to it.stillPath?.let { p ->
                            tmdbClient.imageUrlSync(p, "w500")
                        })
                    }.orEmpty()
                }
            }.awaitAll().toMap()
        }

        return parsedVideos.map { (vf, parsed) ->
            val seasonMap = seasonsData[parsed.season].orEmpty()
            val meta = seasonMap[parsed.episode]
            val fallbackTitle = EpisodeFileMatcher.baseName(vf.path)
                .replace(Regex("[._]+"), " ")
                .trim()
                .ifBlank { "Серия ${parsed.episode}" }
            val extSubs = EpisodeFileMatcher.findExternalSubtitles(
                files = files,
                targetVideo = vf,
                isSerial = true,
                targetSeason = parsed.season,
                targetEpisode = parsed.episode
            ).map { sf ->
                val label = EpisodeFileMatcher.subtitleLabel(sf.path)
                ExternalSubtitle(
                    label = label,
                    url = torrServerClient.playUrl(sf.path, hash, sf.id),
                    lang = TrackSelector.detectLang(null, label)
                )
            }
            EpisodePlaylistItem(
                season = parsed.season,
                episode = parsed.episode,
                title = meta?.first?.ifBlank { fallbackTitle } ?: fallbackTitle,
                fileId = vf.id,
                path = vf.path,
                streamUrl = torrServerClient.playUrl(vf.path, hash, vf.id),
                stillUrl = meta?.second,
                externalSubtitles = extSubs
            )
        }.sortedWith(compareBy({ it.season }, { it.episode }, { EpisodeFileMatcher.naturalKey(it.path).lowercase() }))
    }

    private suspend fun persistLaunchHistory(details: TmdbDetails, session: PlaybackSession) {
        val existing = historyDao.getByKey(details.mediaKey)
        historyDao.upsert(
            (existing ?: WatchHistoryEntity(
                mediaKey = details.mediaKey,
                tmdbId = details.id,
                mediaType = details.mediaType,
                title = details.displayTitle,
                originalTitle = details.displayOriginalTitle,
                posterPath = details.posterPath,
                backdropPath = details.backdropPath,
                year = details.year,
                rating = details.voteAverage
            )).copy(
                title = details.displayTitle,
                posterPath = details.posterPath,
                backdropPath = details.backdropPath,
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
