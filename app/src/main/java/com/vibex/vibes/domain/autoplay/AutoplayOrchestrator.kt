package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.db.EpisodeProgressDao
import com.vibex.vibes.data.db.WatchHistoryDao
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.jacred.JacRedClient
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.SettingsRepository
import com.vibex.vibes.data.settings.TorrServerMode
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrServerManager
import com.vibex.vibes.torrserver.TorrServerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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
    private val playlistBuilder = PlaylistBuilder(
        tmdbClient = tmdbClient,
        torrServerClient = torrServerClient,
        proxyUrlProvider = { settingsRepository.current().tmdbProxyUrl }
    )
    private val sessionOpener = TorrentSessionOpener(
        torrServerClient = torrServerClient,
        tmdbClient = tmdbClient,
        historyDao = historyDao,
        episodeProgressDao = episodeProgressDao,
        playlistBuilder = playlistBuilder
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
                emit(LaunchState.FallbackManual(torrServerUnavailableMessage(), emptyList()))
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
                    val session = sessionOpener.tryOpenSource(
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
                        emit(finalizeReadySession(details, enriched))
                        return@flow
                    }
                    skipKeys.add(savedLink)
                    if (!savedHash.isNullOrBlank()) skipKeys.add(savedHash)
                    activeHash = cleanupFailedAttempt(activeHash)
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
                emit(LaunchState.FallbackManual("Подходящие источники не найдены", emptyList()))
                return@flow
            }

            val rankCtx = buildRankContext(
                details = details,
                settings = settings,
                season = season,
                episode = episode,
                skipKeys = skipKeys,
                preferDetailsUrl = history?.lastTorrentDetails,
                preferTitle = history?.lastTorrentTitle
            )
            val ranked = rankCandidates(
                analyzed = analyzed,
                preferredRelease = preferredRelease,
                ctx = rankCtx,
                limit = AutoplayRanker.MAX_ATTEMPTS
            )

            if (ranked.isEmpty()) {
                emit(LaunchState.FallbackManual("Цифровые релизы пока не найдены", cachedResults))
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
                val session = sessionOpener.tryOpenSource(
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
                    emit(finalizeReadySession(details, enriched))
                    return@flow
                }
                skipKeys.add(attempt.release.key)
                activeHash = cleanupFailedAttempt(activeHash)
            }

            emit(LaunchState.FallbackManual("Не удалось подключиться к источникам", cachedResults))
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
                emit(LaunchState.FallbackManual(torrServerUnavailableMessage(), allPickerResults))
                return@flow
            }

            val selectedLink = selected.resolvedLink
            if (selectedLink.isNullOrBlank()) {
                emit(LaunchState.FallbackManual("Некорректная ссылка на источник", allPickerResults))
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
            val directSession = sessionOpener.tryOpenSource(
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
                emit(finalizeReadySession(details, enriched))
                return@flow
            }

            // Failed — clean up and fall back to similar releases without returning to picker
            skipKeys.add(selected.uniqueKey)
            skipKeys.add(selectedLink)
            if (activeHash.isNotEmpty()) skipKeys.add(activeHash)
            activeHash = cleanupFailedAttempt(activeHash)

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

            val rankCtx = buildRankContext(
                details = details,
                settings = settings,
                season = season,
                episode = episode,
                skipKeys = skipKeys
            )
            val candidates = rankCandidates(
                analyzed = analyzedPool,
                preferredRelease = reference,
                ctx = rankCtx,
                limit = 3
            )

            val reasonPrefix = firstFailReason ?: "Раздача не отвечает"
            for (attempt in candidates) {
                currentCoroutineContext().ensureActive()
                val link = attempt.release.item.resolvedLink ?: continue
                val src = CandidateSource(
                    title = attempt.release.title,
                    link = link,
                    details = attempt.release.item.details,
                    ffprobe = attempt.release.item.ffprobe,
                    note = "Запущен похожий источник"
                )
                val fallbackSession = sessionOpener.tryOpenSource(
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
                        note = "Запущен похожий источник",
                        triedTorrentKeys = (skipKeys + attempt.release.key + link + fallbackSession.torrentHash)
                            .filter { it.isNotBlank() }
                            .toSet()
                    )
                    emit(finalizeReadySession(details, enriched))
                    return@flow
                }
                skipKeys.add(attempt.release.key)
                skipKeys.add(link)
                if (activeHash.isNotEmpty()) skipKeys.add(activeHash)
                activeHash = cleanupFailedAttempt(activeHash)
            }

            emit(LaunchState.FallbackManual(firstFailReason ?: "Не удалось запустить источник", allPickerResults))
        } catch (ce: CancellationException) {
            if (activeHash.isNotEmpty()) {
                runCatching { torrServerClient.dropTorrent(activeHash) }
            }
            throw ce
        }
    }

    private fun torrServerUnavailableMessage(): String =
        if (torrServerManager.isExternalMode()) {
            val detail = (torrServerManager.state.value as? TorrServerState.Error)?.message
            if (!detail.isNullOrBlank()) {
                "Не удалось подключиться к внешнему TorrServer: $detail"
            } else {
                "Не удалось подключиться к внешнему TorrServer"
            }
        } else {
            "Не удалось запустить встроенный TorrServer"
        }

    private fun buildRankContext(
        details: TmdbDetails,
        settings: AppSettings,
        season: Int,
        episode: Int,
        skipKeys: Set<String>,
        preferDetailsUrl: String? = null,
        preferTitle: String? = null
    ): RankContext {
        val seasonCounts = details.seasons
            .filter { it.seasonNumber > 0 }
            .associate { it.seasonNumber to it.episodeCount }
        return RankContext(
            isSerial = details.isTv,
            originalLanguage = details.originalLanguage,
            runtimeMinutes = details.avgRuntimeMinutes,
            seasonEpisodeCounts = seasonCounts,
            targetSeason = season,
            targetEpisode = episode,
            maxQuality = settings.maxQuality,
            hdrAllowed = settings.hdrEnabled,
            preferDetailsUrl = preferDetailsUrl,
            preferTitle = preferTitle,
            skipKeys = skipKeys,
            sizePreset = settings.torrentSizePreset,
            audioPreference = settings.audioPreference
        )
    }

    private suspend fun finalizeReadySession(details: TmdbDetails, session: PlaybackSession): LaunchState.Ready {
        persistLaunchHistory(details, session)
        pruneIfEmbedded(session.torrentHash)
        return LaunchState.Ready(session)
    }

    private suspend fun cleanupFailedAttempt(activeHash: String): String {
        if (activeHash.isNotEmpty()) {
            torrServerClient.dropTorrent(activeHash)
        }
        return ""
    }

    private suspend fun pruneIfEmbedded(keepHash: String) {
        if (settingsRepository.current().torrServerMode == TorrServerMode.EMBEDDED) {
            runCatching { torrServerClient.pruneOldTorrents(keepHash = keepHash, maxKeep = 8) }
        }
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

    companion object {
        internal fun isPreloadSatisfied(preloadedBytes: Long, preloadSize: Long): Boolean =
            TorrentSessionOpener.isPreloadSatisfied(preloadedBytes, preloadSize)

        internal fun rankCandidates(
            analyzed: List<AnalyzedRelease>,
            preferredRelease: ReleasePreference?,
            ctx: RankContext,
            limit: Int
        ): List<RankedRelease> {
            if (preferredRelease == null) {
                return AutoplayRanker.rankAnalyzed(
                    analyzedReleases = analyzed,
                    ctx = ctx,
                    limit = limit
                )
            }
            val similar = AutoplayRanker.rankSimilar(
                analyzedReleases = analyzed,
                reference = preferredRelease,
                ctx = ctx,
                limit = limit
            )
            if (similar.size >= limit) return similar
            val usedKeys = similar.map { it.release.key }.toSet()
            val extra = AutoplayRanker.rankAnalyzed(
                analyzedReleases = analyzed,
                ctx = ctx,
                limit = limit
            ).filter { it.release.key !in usedKeys }
            return (similar + extra).take(limit)
        }
    }
}
