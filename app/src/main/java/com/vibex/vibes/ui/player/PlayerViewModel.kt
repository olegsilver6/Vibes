package com.vibex.vibes.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.EpisodeProgressEntity
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.SubtitleColor
import com.vibex.vibes.data.settings.SubtitleSize
import com.vibex.vibes.data.skip.SkipSegment
import com.vibex.vibes.data.skip.SkipSegmentType
import com.vibex.vibes.domain.autoplay.AutoplayRanker
import com.vibex.vibes.domain.autoplay.EpisodePlaylistItem
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.domain.autoplay.ManualIntroPref
import com.vibex.vibes.domain.autoplay.MediaTrackCandidate
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.domain.autoplay.TrackPreference
import com.vibex.vibes.domain.autoplay.TrackSelector
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TorrentLiveStats(
    val downloadSpeedBytesPerSec: Double = 0.0,
    val activePeers: Int = 0,
    val totalPeers: Int = 0
)

data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val historyDao = app.database.watchHistoryDao()
    private val episodeDao = app.database.episodeProgressDao()
    private val tsClient = app.torrServerClient
    private val tsManager = app.torrServerManager
    private val settingsRepo = app.settingsRepository

    val settings: StateFlow<AppSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _session = MutableStateFlow<PlaybackSession?>(null)
    val session: StateFlow<PlaybackSession?> = _session.asStateFlow()

    val stats: StateFlow<TorrentLiveStats> = statsPollingFlow(_session) { cur ->
        val st = tsClient.fetchStat(cur.statUrl) ?: tsClient.getTorrent(cur.torrentHash)
        st?.let {
            TorrentLiveStats(
                downloadSpeedBytesPerSec = it.downloadSpeed,
                activePeers = it.activePeers,
                totalPeers = it.totalPeers
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000L), TorrentLiveStats())

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val _savedPref = MutableStateFlow(TrackPreference())
    val savedPref: StateFlow<TrackPreference> = _savedPref.asStateFlow()

    private val _prefLoaded = MutableStateFlow(false)
    val prefLoaded: StateFlow<Boolean> = _prefLoaded.asStateFlow()

    private val _skipSegments = MutableStateFlow<List<SkipSegment>>(emptyList())
    val skipSegments: StateFlow<List<SkipSegment>> = _skipSegments.asStateFlow()

    private val _skipLookupCompleted = MutableStateFlow(false)
    val skipLookupCompleted: StateFlow<Boolean> = _skipLookupCompleted.asStateFlow()

    private val _manualIntro = MutableStateFlow<ManualIntroPref?>(null)
    val manualIntro: StateFlow<ManualIntroPref?> = _manualIntro.asStateFlow()

    private val _fallbackStatus = MutableStateFlow<String?>(null)
    val fallbackStatus: StateFlow<String?> = _fallbackStatus.asStateFlow()

    private val _fallbackNotice = MutableStateFlow<String?>(null)
    val fallbackNotice: StateFlow<String?> = _fallbackNotice.asStateFlow()

    private val _reconnectTrigger = MutableStateFlow(0)
    val reconnectTrigger: StateFlow<Int> = _reconnectTrigger.asStateFlow()

    private val _terminalError = MutableStateFlow<String?>(null)
    val terminalError: StateFlow<String?> = _terminalError.asStateFlow()

    private var skipJob: Job? = null
    private var preloadNextJob: Job? = null
    private var fallbackJob: Job? = null
    private var preloadedNextFileId: Int = -1
    private var cachedImdbTmdbId: Int = 0
    private var cachedImdbId: String? = null
    private var playbackConfirmed = false
    private var currentSessionFailed = false
    private var fallbackAttempts = 0
    private var midPlaybackRetryUsed = false

    fun isPlaybackConfirmed(): Boolean = playbackConfirmed

    fun clearFallbackNotice() {
        _fallbackNotice.value = null
    }

    fun updateProgress(positionMs: Long, durationMs: Long, bufferedMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        _progress.value = PlaybackProgress(
            positionMs = safePos,
            durationMs = safeDur,
            bufferedMs = bufferedMs.coerceAtLeast(0L)
        )
        if (safeDur > 180_000L) {
            val cur = _session.value ?: return
            val next = nextEpisode(cur) ?: return
            if (next.fileId != preloadedNextFileId) {
                val outroStartMs = _skipSegments.value.firstOrNull { it.type == SkipSegmentType.OUTRO }?.startMs
                val nearEnd = (outroStartMs != null && outroStartMs > 60_000L && safePos >= outroStartMs - 120_000L) ||
                    (safeDur - safePos) <= 150_000L
                if (nearEnd) {
                    preloadedNextFileId = next.fileId
                    preloadNextJob?.cancel()
                    preloadNextJob = viewModelScope.launch {
                        tsClient.triggerPreload(tsClient.preloadUrl(next.path, cur.torrentHash, next.fileId))
                    }
                }
            }
        }
    }

    fun init(initialSession: PlaybackSession) {
        if (_session.value?.torrentHash == initialSession.torrentHash &&
            _session.value?.fileId == initialSession.fileId
        ) return

        _session.value = initialSession
        _progress.value = PlaybackProgress(positionMs = initialSession.startPositionMs)
        _fallbackStatus.value = null
        _fallbackNotice.value = initialSession.note?.takeIf { it.isNotBlank() }
        _terminalError.value = null
        playbackConfirmed = false
        currentSessionFailed = false
        fallbackAttempts = 0
        midPlaybackRetryUsed = false
        fallbackJob?.cancel()
        fallbackJob = null
        preloadedNextFileId = -1
        preloadNextJob?.cancel()
        preloadNextJob = null
        tsManager.setPlayingActive(true)
        fetchSkipSegments(initialSession)

        _prefLoaded.value = false
        viewModelScope.launch {
            try {
                val h = historyDao.getByKey(initialSession.mediaKey)
                if (h != null) {
                    _savedPref.value = TrackPreference(
                        audioLang = h.preferredAudioLang,
                        audioVoice = h.preferredAudioVoice,
                        subtitlesEnabled = h.subtitlesEnabled,
                        subLang = h.preferredSubLang,
                        subKind = h.preferredSubKind,
                        subLabel = h.preferredSubLabel
                    )
                    _manualIntro.value = if (
                        initialSession.mediaType == "tv" &&
                        h.manualIntroDurationMs in ManualIntroPref.MIN_INTRO_MS..ManualIntroPref.MAX_INTRO_MS
                    ) {
                        ManualIntroPref(h.manualIntroDurationMs, h.manualIntroStartMs)
                    } else null
                } else {
                    _manualIntro.value = null
                }
            } finally {
                _prefLoaded.value = true
            }
        }
    }

    private fun currentPlaylistIndex(s: PlaybackSession): Int {
        val byFileId = s.playlist.indexOfFirst { it.fileId == s.fileId }
        if (byFileId >= 0) return byFileId
        return s.playlist.indexOfFirst { it.season == s.season && it.episode == s.episode }
    }

    fun nextEpisode(s: PlaybackSession? = _session.value): EpisodePlaylistItem? {
        if (s == null || s.playlist.isEmpty()) return null
        val idx = currentPlaylistIndex(s)
        return if (idx >= 0 && idx + 1 < s.playlist.size) s.playlist[idx + 1] else null
    }

    fun prevEpisode(s: PlaybackSession? = _session.value): EpisodePlaylistItem? {
        if (s == null || s.playlist.isEmpty()) return null
        val idx = currentPlaylistIndex(s)
        return if (idx > 0) s.playlist[idx - 1] else null
    }

    fun switchToEpisode(
        item: EpisodePlaylistItem,
        currentPositionMs: Long = _progress.value.positionMs,
        currentDurationMs: Long = _progress.value.durationMs,
        markCurrentWatched: Boolean = false
    ): PlaybackSession? {
        val prev = _session.value ?: return null
        val prevOutroStartMs = _skipSegments.value.firstOrNull { it.type == SkipSegmentType.OUTRO }?.startMs
        val prevPercent = if (markCurrentWatched) {
            100
        } else {
            PlaybackCompletion.effectiveProgressPercent(
                positionMs = currentPositionMs,
                durationMs = currentDurationMs,
                outroStartMs = prevOutroStartMs,
                isTv = true
            )
        }
        val prevSavedPos = if (markCurrentWatched && currentDurationMs > 0L) {
            currentDurationMs
        } else {
            currentPositionMs.coerceAtLeast(0L)
        }

        val updated = prev.copy(
            fileId = item.fileId,
            filePath = item.path,
            streamUrl = item.streamUrl,
            statUrl = tsClient.statUrl(item.path, prev.torrentHash, item.fileId),
            externalSubtitles = item.externalSubtitles,
            season = item.season,
            episode = item.episode,
            episodeTitle = item.title,
            startPositionMs = 0L
        )
        _session.value = updated
        _progress.value = PlaybackProgress()
        currentSessionFailed = false
        playbackConfirmed = false
        midPlaybackRetryUsed = false
        preloadedNextFileId = -1
        preloadNextJob?.cancel()
        preloadNextJob = null
        fetchSkipSegments(updated)
        viewModelScope.launch {
            if (prev.mediaType == "tv" && prev.season > 0 && prev.episode > 0 && (markCurrentWatched || currentDurationMs > 0L)) {
                episodeDao.upsert(
                    EpisodeProgressEntity(
                        mediaKey = prev.mediaKey,
                        season = prev.season,
                        episode = prev.episode,
                        positionMs = prevSavedPos,
                        durationMs = currentDurationMs.coerceAtLeast(0L),
                        progressPercent = prevPercent,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            val existing = historyDao.getByKey(updated.mediaKey)
            historyDao.upsert(
                (existing ?: WatchHistoryEntity(
                    mediaKey = updated.mediaKey,
                    tmdbId = updated.tmdbId,
                    mediaType = updated.mediaType,
                    title = updated.title,
                    originalTitle = updated.originalTitle,
                    posterPath = updated.posterPath,
                    backdropPath = updated.backdropPath,
                    year = updated.year,
                    rating = updated.rating
                )).copy(
                    lastSeason = updated.season,
                    lastEpisode = updated.episode,
                    episodeTitle = updated.episodeTitle,
                    positionMs = 0L,
                    durationMs = 0L,
                    progressPercent = 0,
                    lastTorrentTitle = updated.torrentTitle,
                    lastTorrentLink = updated.torrentLink,
                    lastTorrentDetails = updated.torrentDetails,
                    lastTorrentHash = updated.torrentHash,
                    lastFileId = updated.fileId,
                    lastFilePath = updated.filePath,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return updated
    }

    private fun fetchSkipSegments(session: PlaybackSession) {
        skipJob?.cancel()
        _skipSegments.value = emptyList()
        _skipLookupCompleted.value = false
        if (session.mediaType != "tv" || session.season <= 0 || session.episode <= 0) return
        skipJob = viewModelScope.launch {
            try {
                val imdbId = if (cachedImdbTmdbId == session.tmdbId && cachedImdbId != null) {
                    cachedImdbId
                } else {
                    val repoCached = app.imdbRatingRepository.cachedImdbId("tv:${session.tmdbId}")
                    val resolved = repoCached ?: app.tmdbClient.externalIds("tv", session.tmdbId)
                    if (resolved != null) {
                        cachedImdbTmdbId = session.tmdbId
                        cachedImdbId = resolved
                    }
                    resolved
                }
                if (imdbId == null && session.tmdbId <= 0) return@launch
                val segments = app.skipIntroClient.fetchSegments(
                    imdbId = imdbId,
                    season = session.season,
                    episode = session.episode,
                    tmdbId = session.tmdbId
                )
                if (_session.value?.season == session.season && _session.value?.episode == session.episode) {
                    _skipSegments.value = segments
                }
            } finally {
                if (_session.value?.season == session.season && _session.value?.episode == session.episode) {
                    _skipLookupCompleted.value = true
                }
            }
        }
    }

    fun saveManualIntro(durationMs: Long, startMs: Long) {
        val s = _session.value ?: return
        if (s.mediaType != "tv") return
        val cleanDur = durationMs.coerceIn(ManualIntroPref.MIN_INTRO_MS, ManualIntroPref.MAX_INTRO_MS)
        val cleanStart = if (startMs in 0L..ManualIntroPref.FIXED_START_MAX_MS) startMs else -1L
        _manualIntro.value = ManualIntroPref(cleanDur, cleanStart)
        viewModelScope.launch {
            val existing = historyDao.getByKey(s.mediaKey) ?: WatchHistoryEntity(
                mediaKey = s.mediaKey,
                tmdbId = s.tmdbId,
                mediaType = s.mediaType,
                title = s.title,
                originalTitle = s.originalTitle,
                posterPath = s.posterPath,
                backdropPath = s.backdropPath,
                year = s.year,
                rating = s.rating,
                lastSeason = s.season,
                lastEpisode = s.episode,
                episodeTitle = s.episodeTitle,
                lastTorrentTitle = s.torrentTitle,
                lastTorrentLink = s.torrentLink,
                lastTorrentDetails = s.torrentDetails,
                lastTorrentHash = s.torrentHash,
                lastFileId = s.fileId,
                lastFilePath = s.filePath
            )
            historyDao.upsert(
                existing.copy(
                    manualIntroDurationMs = cleanDur,
                    manualIntroStartMs = cleanStart,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearManualIntro() {
        val s = _session.value ?: return
        _manualIntro.value = null
        viewModelScope.launch {
            val existing = historyDao.getByKey(s.mediaKey) ?: return@launch
            historyDao.upsert(
                existing.copy(
                    manualIntroDurationMs = 0L,
                    manualIntroStartMs = -1L,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun markPlaybackConfirmed() {
        if (!currentSessionFailed) {
            playbackConfirmed = true
        }
    }

    fun clearFailedTorrentFromHistory(failed: PlaybackSession) {
        viewModelScope.launch {
            val existing = historyDao.getByKey(failed.mediaKey) ?: return@launch
            val sameHash = failed.torrentHash.isNotBlank() &&
                existing.lastTorrentHash.equals(failed.torrentHash, ignoreCase = true)
            val sameLink = failed.torrentLink.isNotBlank() &&
                existing.lastTorrentLink == failed.torrentLink
            if (sameHash || sameLink) {
                historyDao.upsert(
                    existing.copy(
                        lastTorrentTitle = null,
                        lastTorrentLink = null,
                        lastTorrentDetails = null,
                        lastTorrentHash = null,
                        lastFileId = 0,
                        lastFilePath = null
                    )
                )
            }
        }
    }

    fun retryCurrentSession(currentPositionMs: Long = _progress.value.positionMs) {
        val cur = _session.value ?: return
        fallbackJob?.cancel()
        fallbackJob = null
        currentSessionFailed = false
        _fallbackStatus.value = null
        _terminalError.value = null
        _session.value = cur.copy(startPositionMs = currentPositionMs.coerceAtLeast(0L))
        _reconnectTrigger.update { it + 1 }
    }

    fun handlePlaybackError(errorCodeName: String, currentPositionMs: Long = _progress.value.positionMs) {
        if (currentSessionFailed) return
        currentSessionFailed = true
        val failed = _session.value ?: return
        val resumePosMs = currentPositionMs.coerceAtLeast(0L)
        if (!playbackConfirmed) {
            clearFailedTorrentFromHistory(failed)
        }

        // Level 1: One silent reconnect at the same position on mid-playback drops
        if (playbackConfirmed && !midPlaybackRetryUsed) {
            midPlaybackRetryUsed = true
            fallbackJob?.cancel()
            fallbackJob = viewModelScope.launch {
                _terminalError.value = null
                _fallbackStatus.value = "Потеряна связь с потоком — переподключаемся…"
                runCatching { tsManager.ensureReady() }
                currentSessionFailed = false
                _fallbackStatus.value = null
                _session.value = failed.copy(startPositionMs = resumePosMs)
                _reconnectTrigger.update { it + 1 }
            }
            return
        }

        // Level 2: Similarity-guided auto-fallback (both auto and manually selected torrents)
        val details = failed.tmdbDetails
        val canFallback = details != null && fallbackAttempts < MAX_FALLBACK_ATTEMPTS

        if (!canFallback) {
            _fallbackStatus.value = null
            _terminalError.value = "Ошибка воспроизведения: $errorCodeName"
            return
        }
        val detailsForFallback = details!!

        fallbackAttempts++
        val attemptNum = fallbackAttempts
        val nextSkip = buildSet {
            addAll(failed.triedTorrentKeys)
            if (failed.torrentLink.isNotBlank()) add(failed.torrentLink)
            if (failed.torrentHash.isNotBlank()) {
                add(failed.torrentHash)
                add("magnet:?xt=urn:btih:${failed.torrentHash}")
            }
        }
        val isDecodeError = errorCodeName.contains("DECOD", ignoreCase = true) ||
            errorCodeName.contains("AUDIO_TRACK", ignoreCase = true)
        val reference = (
            failed.preferredRelease ?: AutoplayRanker.preferenceFromTitle(
                title = failed.torrentTitle,
                detailsUrl = failed.torrentDetails,
                originalLanguage = detailsForFallback.originalLanguage
            )
            ).copy(avoidDecodeFormat = isDecodeError)
        val overridePos = if (playbackConfirmed) resumePosMs else null

        fallbackJob?.cancel()
        fallbackJob = viewModelScope.launch {
            _terminalError.value = null
            _fallbackStatus.value = "Ошибка воспроизведения ($errorCodeName) — подбираем похожую раздачу…"
            if (failed.torrentHash.isNotBlank()) {
                runCatching { tsClient.dropTorrent(failed.torrentHash) }
            }
            app.autoplayOrchestrator.launchAutoplay(
                details = detailsForFallback,
                season = failed.season,
                episode = failed.episode,
                episodeTitle = failed.episodeTitle,
                extraSkipKeys = nextSkip,
                skipHistory = true,
                preferredRelease = reference,
                overrideStartPositionMs = overridePos
            ).collect { st ->
                when (st) {
                    is LaunchState.StartingServer,
                    is LaunchState.SearchingReleases -> {
                        _fallbackStatus.value = "Ищем похожую раздачу (попытка $attemptNum/$MAX_FALLBACK_ATTEMPTS)…"
                    }
                    is LaunchState.ConnectingTorrent -> {
                        _fallbackStatus.value = "Подключаемся: ${st.title.take(56)}"
                    }
                    is LaunchState.Buffering -> {
                        _fallbackStatus.value = "Буферизация похожей раздачи (${(st.progress * 100).toInt()}%)..."
                    }
                    is LaunchState.Ready -> {
                        val nextSession = st.session
                        app.activePlaybackSession = nextSession
                        currentSessionFailed = false
                        playbackConfirmed = false
                        midPlaybackRetryUsed = false
                        preloadedNextFileId = -1
                        preloadNextJob?.cancel()
                        preloadNextJob = null
                        _fallbackStatus.value = null
                        _fallbackNotice.value = "Переключено на похожую раздачу"
                        _terminalError.value = null
                        _progress.value = PlaybackProgress(positionMs = nextSession.startPositionMs)
                        _session.value = nextSession
                        fetchSkipSegments(nextSession)
                    }
                    is LaunchState.FallbackManual -> {
                        _fallbackStatus.value = null
                        _terminalError.value = "Ошибка воспроизведения: $errorCodeName\n${st.reason}"
                    }
                    LaunchState.Idle -> Unit
                }
            }
        }
    }

    fun saveProgress(positionMs: Long, durationMs: Long, forceCompleted: Boolean = false) {
        if (currentSessionFailed && !playbackConfirmed) return
        val s = _session.value ?: return
        val outroStartMs = _skipSegments.value.firstOrNull { it.type == SkipSegmentType.OUTRO }?.startMs
        val percent = if (forceCompleted) {
            100
        } else {
            PlaybackCompletion.effectiveProgressPercent(
                positionMs = positionMs,
                durationMs = durationMs,
                outroStartMs = outroStartMs,
                isTv = s.mediaType == "tv"
            )
        }
        viewModelScope.launch {
            val existing = historyDao.getByKey(s.mediaKey)
            historyDao.upsert(
                (existing ?: WatchHistoryEntity(
                    mediaKey = s.mediaKey,
                    tmdbId = s.tmdbId,
                    mediaType = s.mediaType,
                    title = s.title,
                    originalTitle = s.originalTitle,
                    posterPath = s.posterPath,
                    backdropPath = s.backdropPath,
                    year = s.year,
                    rating = s.rating
                )).copy(
                    lastSeason = s.season,
                    lastEpisode = s.episode,
                    episodeTitle = s.episodeTitle,
                    positionMs = positionMs.coerceAtLeast(0L),
                    durationMs = durationMs.coerceAtLeast(0L),
                    progressPercent = percent,
                    lastTorrentTitle = s.torrentTitle,
                    lastTorrentLink = s.torrentLink,
                    lastTorrentDetails = s.torrentDetails,
                    lastTorrentHash = s.torrentHash,
                    lastFileId = s.fileId,
                    lastFilePath = s.filePath,
                    updatedAt = System.currentTimeMillis()
                )
            )
            if (s.mediaType == "tv" && s.season > 0 && s.episode > 0) {
                episodeDao.upsert(
                    EpisodeProgressEntity(
                        mediaKey = s.mediaKey,
                        season = s.season,
                        episode = s.episode,
                        positionMs = positionMs.coerceAtLeast(0L),
                        durationMs = durationMs.coerceAtLeast(0L),
                        progressPercent = percent,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun rememberAudioChoice(candidate: MediaTrackCandidate) {
        val s = _session.value ?: return
        val voice = TrackSelector.normVoice(candidate.voice.ifBlank { candidate.label })
        _savedPref.update { it.copy(audioLang = candidate.lang, audioVoice = voice) }
        viewModelScope.launch {
            val existing = historyDao.getByKey(s.mediaKey) ?: return@launch
            historyDao.upsert(
                existing.copy(
                    preferredAudioLang = candidate.lang,
                    preferredAudioVoice = voice,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun rememberSubtitleChoice(candidate: MediaTrackCandidate?) {
        val s = _session.value ?: return
        _savedPref.update {
            if (candidate == null) {
                it.copy(subtitlesEnabled = false)
            } else {
                it.copy(
                    subtitlesEnabled = true,
                    subLang = candidate.lang,
                    subKind = candidate.subKind,
                    subLabel = candidate.label
                )
            }
        }
        viewModelScope.launch {
            val existing = historyDao.getByKey(s.mediaKey) ?: return@launch
            historyDao.upsert(
                existing.copy(
                    subtitlesEnabled = candidate != null,
                    preferredSubLang = candidate?.lang ?: existing.preferredSubLang,
                    preferredSubKind = candidate?.subKind ?: existing.preferredSubKind,
                    preferredSubLabel = candidate?.label ?: existing.preferredSubLabel,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun setSubtitleSize(size: SubtitleSize) {
        viewModelScope.launch { settingsRepo.setSubtitleSize(size) }
    }

    fun setSubtitleColor(color: SubtitleColor) {
        viewModelScope.launch { settingsRepo.setSubtitleColor(color) }
    }

    fun releaseTorrent() {
        fallbackJob?.cancel()
        fallbackJob = null
        tsManager.setPlayingActive(false)
        val hash = _session.value?.torrentHash.orEmpty()
        if (hash.isNotBlank()) {
            viewModelScope.launch { tsClient.dropTorrent(hash) }
        }
    }

    override fun onCleared() {
        fallbackJob?.cancel()
        fallbackJob = null
        tsManager.setPlayingActive(false)
        super.onCleared()
    }

    companion object {
        private const val MAX_FALLBACK_ATTEMPTS = 3

        @OptIn(ExperimentalCoroutinesApi::class)
        internal fun statsPollingFlow(
            sessionFlow: Flow<PlaybackSession?>,
            intervalMs: Long = 2_000L,
            fetcher: suspend (PlaybackSession) -> TorrentLiveStats?
        ): Flow<TorrentLiveStats> = sessionFlow
            .distinctUntilChangedBy { it?.let { s -> "${s.torrentHash}:${s.fileId}:${s.statUrl}" } }
            .flatMapLatest { cur ->
                flow {
                    if (cur == null) {
                        emit(TorrentLiveStats())
                        return@flow
                    }
                    while (currentCoroutineContext().isActive) {
                        fetcher(cur)?.let { emit(it) }
                        delay(intervalMs)
                    }
                }
            }
    }
}
