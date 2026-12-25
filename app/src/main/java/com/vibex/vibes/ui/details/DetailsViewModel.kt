package com.vibex.vibes.ui.details

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.EpisodeProgressEntity
import com.vibex.vibes.data.db.FavoriteEntity
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.domain.autoplay.AutoplayRanker
import com.vibex.vibes.domain.autoplay.EpisodeFileMatcher
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.torrserver.TorrentFileStat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val details: TmdbDetails? = null,
    val isFavorite: Boolean = false,
    val history: WatchHistoryEntity? = null,
    val episodeProgress: Map<Pair<Int, Int>, EpisodeProgressEntity> = emptyMap(),
    val selectedSeason: Int = 1,
    val episodes: List<TmdbEpisode> = emptyList(),
    val isLoadingEpisodes: Boolean = false,
    val launchState: LaunchState = LaunchState.Idle,
    val showPicker: Boolean = false,
    val isSearchingTorrents: Boolean = false,
    val torrents: List<JacRedResult> = emptyList(),
    val selectedTorrent: JacRedResult? = null,
    val selectedTorrentHash: String = "",
    val torrentFiles: List<TorrentFileStat> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val pickerError: String? = null,
    val tmdbProxyUrl: String = ""
)

class DetailsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val tmdb = app.tmdbClient
    private val jacRed = app.jacRedClient
    private val favoriteDao = app.database.favoriteDao()
    private val historyDao = app.database.watchHistoryDao()
    private val episodeDao = app.database.episodeProgressDao()

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var launchJob: Job? = null
    private var warmupJob: Job? = null
    private var warmedHash: String = ""
    private var launchedPlayback: Boolean = false
    private var observedKey: String? = null
    private var autoLaunchConsumed = false
    private var openPickerConsumed = false
    private var pendingSeason = 0
    private var pendingEpisode = 0
    private var pendingEpisodeTitle = ""

    fun load(
        mediaType: String,
        tmdbId: Int,
        autoLaunch: Boolean = false,
        initialSeason: Int = 0,
        initialEpisode: Int = 0,
        initialOpenPicker: Boolean = false
    ) {
        val key = "$mediaType:$tmdbId"
        if (observedKey != key) {
            observedKey = key
            viewModelScope.launch {
                favoriteDao.observeIsFavorite(key).collect { fav ->
                    _uiState.update { it.copy(isFavorite = fav) }
                }
            }
            viewModelScope.launch {
                historyDao.observeByKey(key).collect { h ->
                    _uiState.update { it.copy(history = h) }
                }
            }
            viewModelScope.launch {
                episodeDao.observeForShow(key).collect { list ->
                    _uiState.update {
                        it.copy(episodeProgress = list.associateBy { ep -> ep.season to ep.episode })
                    }
                }
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val proxy = app.settingsRepository.current().tmdbProxyUrl
            val details = tmdb.details(mediaType, tmdbId)
            if (details == null) {
                _uiState.update { it.copy(isLoading = false, error = "Не удалось загрузить информацию о тайтле") }
                return@launch
            }
            app.imdbRatingRepository.registerImdbId(details.mediaKey, details.externalIds?.imdbId)
            val history = historyDao.getByKey(key)
            val epMap = if (details.isTv) {
                episodeDao.getForShow(key).associateBy { it.season to it.episode }
            } else emptyMap()

            val defaultSeason = when {
                initialSeason > 0 -> initialSeason
                details.isTv -> {
                    if (history != null && history.lastSeason > 0) history.lastSeason
                    else details.seasons.firstOrNull { it.seasonNumber > 0 }?.seasonNumber ?: 1
                }
                else -> 1
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    details = details,
                    history = history,
                    episodeProgress = epMap,
                    selectedSeason = defaultSeason,
                    tmdbProxyUrl = proxy
                )
            }

            if (details.isTv) {
                loadSeason(defaultSeason)
            }

            if (autoLaunch && !autoLaunchConsumed) {
                autoLaunchConsumed = true
                playPrimary()
            } else if (initialOpenPicker && !openPickerConsumed) {
                openPickerConsumed = true
                openPicker()
            } else if (history != null) {
                startWarmup(details, history)
            }
        }
    }

    private fun startWarmup(details: TmdbDetails, history: WatchHistoryEntity) {
        val savedLink = history.lastTorrentLink?.takeIf { it.isNotBlank() }
            ?: history.lastTorrentHash?.takeIf { it.isNotBlank() }?.let { "magnet:?xt=urn:btih:$it" }
            ?: return
        warmupJob?.cancel()
        warmupJob = viewModelScope.launch(Dispatchers.IO) {
            if (!app.torrServerManager.ensureReady()) return@launch
            val poster = tmdb.imageUrl(details.posterPath, "w342").orEmpty()
            val added = app.torrServerClient.addTorrent(
                link = savedLink,
                title = history.lastTorrentTitle?.takeIf { it.isNotBlank() } ?: details.displayTitle,
                poster = poster,
                category = details.mediaType,
                saveToDb = true
            )
            if (added != null && added.hash.isNotBlank()) {
                warmedHash = added.hash
            }
        }
    }

    fun loadSeason(seasonNumber: Int) {
        val d = _uiState.value.details ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(selectedSeason = seasonNumber, isLoadingEpisodes = true) }
            val seasonDetails = tmdb.seasonDetails(d.id, seasonNumber)
            val eps = seasonDetails?.episodes.orEmpty()
            _uiState.update {
                it.copy(
                    episodes = eps,
                    isLoadingEpisodes = false
                )
            }
            if (eps.isNotEmpty()) {
                app.imdbRatingRepository.requestSeasonEpisodeRatings(d.id, seasonNumber, eps)
            }
        }
    }

    fun toggleFavorite() {
        val d = _uiState.value.details ?: return
        viewModelScope.launch {
            if (_uiState.value.isFavorite) {
                favoriteDao.delete(d.mediaKey)
            } else {
                favoriteDao.upsert(
                    FavoriteEntity(
                        mediaKey = d.mediaKey,
                        tmdbId = d.id,
                        mediaType = d.mediaType,
                        title = d.displayTitle,
                        originalTitle = d.displayOriginalTitle,
                        posterPath = d.posterPath,
                        backdropPath = d.backdropPath,
                        year = d.year,
                        rating = d.voteAverage,
                        overview = d.overview.orEmpty()
                    )
                )
            }
        }
    }

    fun resolveNextEpisode(): Pair<Int, Int>? {
        val d = _uiState.value.details ?: return null
        if (!d.isTv) return null
        val h = _uiState.value.history
        val seasons = d.seasons.filter { it.seasonNumber > 0 && it.episodeCount > 0 }.sortedBy { it.seasonNumber }
        if (seasons.isEmpty()) return 1 to 1

        if (h == null || h.lastSeason <= 0 || h.lastEpisode <= 0) {
            return seasons.first().seasonNumber to 1
        }
        val epProg = _uiState.value.episodeProgress[h.lastSeason to h.lastEpisode]
        val percent = epProg?.progressPercent ?: h.progressPercent
        if (percent < PlaybackCompletion.WATCHED_PERCENT) {
            return h.lastSeason to h.lastEpisode
        }
        val curSeason = seasons.firstOrNull { it.seasonNumber == h.lastSeason }
        if (curSeason != null && h.lastEpisode < curSeason.episodeCount) {
            return curSeason.seasonNumber to (h.lastEpisode + 1)
        }
        val nextSeason = seasons.firstOrNull { it.seasonNumber > h.lastSeason }
        return if (nextSeason != null) nextSeason.seasonNumber to 1 else (h.lastSeason to h.lastEpisode)
    }

    fun playPrimary() {
        val d = _uiState.value.details ?: return
        if (d.isTv) {
            val (s, e) = resolveNextEpisode() ?: (1 to 1)
            val title = _uiState.value.episodes.firstOrNull { it.seasonNumber == s && it.episodeNumber == e }?.name.orEmpty()
            playEpisode(s, e, title)
        } else {
            startAutoplay(season = 0, episode = 0, episodeTitle = "")
        }
    }

    fun playEpisode(season: Int, episode: Int, episodeTitle: String) {
        startAutoplay(season, episode, episodeTitle)
    }

    private fun startAutoplay(season: Int, episode: Int, episodeTitle: String) {
        val d = _uiState.value.details ?: return
        pendingSeason = season
        pendingEpisode = episode
        pendingEpisodeTitle = episodeTitle
        launchJob?.cancel()
        launchJob = viewModelScope.launch {
            app.autoplayOrchestrator.launchAutoplay(
                details = d,
                season = season,
                episode = episode,
                episodeTitle = episodeTitle
            ).collect { st ->
                _uiState.update { it.copy(launchState = st) }
                if (st is LaunchState.FallbackManual) {
                    delay(1800)
                    _uiState.update {
                        it.copy(
                            launchState = LaunchState.Idle,
                            torrents = if (st.cachedResults.isNotEmpty()) st.cachedResults else it.torrents
                        )
                    }
                }
            }
        }
    }

    fun cancelLaunch() {
        launchJob?.cancel()
        launchJob = null
        _uiState.update { it.copy(launchState = LaunchState.Idle) }
    }

    fun consumeReadySession(): PlaybackSession? {
        val st = _uiState.value.launchState
        if (st is LaunchState.Ready) {
            launchedPlayback = true
            warmupJob?.cancel()
            warmupJob = null
            _uiState.update {
                it.copy(
                    launchState = LaunchState.Idle,
                    torrents = emptyList(),
                    torrentFiles = emptyList(),
                    selectedTorrent = null
                )
            }
            return st.session
        }
        return null
    }

    override fun onCleared() {
        warmupJob?.cancel()
        val hashToDrop = warmedHash
        if (!launchedPlayback && hashToDrop.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                app.torrServerClient.dropTorrent(hashToDrop)
            }
        }
        super.onCleared()
    }

    fun openPicker() {
        val d = _uiState.value.details
        if (d != null && d.isTv && (pendingSeason <= 0 || pendingEpisode <= 0)) {
            val next = resolveNextEpisode()
            if (next != null) {
                pendingSeason = next.first
                pendingEpisode = next.second
                pendingEpisodeTitle = _uiState.value.episodes
                    .firstOrNull { it.seasonNumber == next.first && it.episodeNumber == next.second }?.name.orEmpty()
            }
        }
        _uiState.update {
            it.copy(
                showPicker = true,
                selectedTorrent = null,
                torrentFiles = emptyList(),
                pickerError = null
            )
        }
        if (_uiState.value.torrents.isEmpty()) {
            searchTorrents()
        }
    }

    fun closePicker() {
        _uiState.update {
            it.copy(
                showPicker = false,
                selectedTorrent = null,
                torrentFiles = emptyList()
            )
        }
    }

    fun backToTorrentList() {
        _uiState.update {
            it.copy(
                selectedTorrent = null,
                torrentFiles = emptyList(),
                isLoadingFiles = false,
                pickerError = null
            )
        }
    }

    private fun searchTorrents() {
        val d = _uiState.value.details ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingTorrents = true, pickerError = null) }
            val s = app.settingsRepository.current()
            val results = jacRed.search(
                title = d.displayTitle,
                originalTitle = d.displayOriginalTitle,
                year = d.year.toIntOrNull() ?: 0,
                isSerial = d.isTv
            ).filter { AutoplayRanker.matchesSettings(AutoplayRanker.analyze(it), s.maxQuality, s.hdrEnabled) }
                .sortedByDescending { it.seeders }
            _uiState.update {
                it.copy(
                    isSearchingTorrents = false,
                    torrents = results,
                    pickerError = if (results.isEmpty()) "Подходящие раздачи не найдены" else null
                )
            }
        }
    }

    fun selectTorrent(item: JacRedResult) {
        val d = _uiState.value.details ?: return
        val link = item.resolvedLink ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedTorrent = item,
                    isLoadingFiles = true,
                    torrentFiles = emptyList(),
                    pickerError = null
                )
            }
            if (!app.torrServerManager.ensureReady()) {
                val msg = if (app.torrServerManager.isExternalMode()) {
                    val detail = (app.torrServerManager.state.value as? com.vibex.vibes.torrserver.TorrServerState.Error)?.message
                    if (!detail.isNullOrBlank()) {
                        "Внешний TorrServer недоступен: $detail"
                    } else {
                        "Внешний TorrServer недоступен"
                    }
                } else {
                    "TorrServer не запущен"
                }
                _uiState.update { it.copy(isLoadingFiles = false, pickerError = msg) }
                return@launch
            }
            val poster = tmdb.imageUrl(d.posterPath, "w342").orEmpty()
            val added = app.torrServerClient.addTorrent(
                link = link,
                title = item.title,
                poster = poster,
                category = d.mediaType
            )
            val hash = added?.hash.orEmpty()
            if (hash.isBlank()) {
                _uiState.update { it.copy(isLoadingFiles = false, pickerError = "Не удалось добавить раздачу") }
                return@launch
            }
            var files = added?.fileStats.orEmpty()
            if (files.isEmpty()) {
                repeat(20) {
                    delay(1000)
                    val st = app.torrServerClient.getTorrent(hash)
                    if (st != null && st.fileStats.isNotEmpty()) {
                        files = st.fileStats
                        return@repeat
                    }
                }
            }
            _uiState.update {
                it.copy(
                    selectedTorrentHash = hash,
                    torrentFiles = files,
                    isLoadingFiles = false,
                    pickerError = if (files.isEmpty()) "Не удалось получить список файлов" else null
                )
            }
        }
    }

    fun selectFile(file: TorrentFileStat) {
        val d = _uiState.value.details ?: return
        val torrent = _uiState.value.selectedTorrent ?: return
        val hash = _uiState.value.selectedTorrentHash
        val link = torrent.resolvedLink ?: return
        val files = _uiState.value.torrentFiles
        val parsed = if (d.isTv) EpisodeFileMatcher.parseEpisodeFromPath(file.path) else null
        val season = if (d.isTv) {
            parsed?.season ?: pendingSeason.takeIf { it > 0 } ?: _uiState.value.selectedSeason.coerceAtLeast(1)
        } else 0
        val episode = if (d.isTv) {
            parsed?.episode ?: pendingEpisode.takeIf { it > 0 } ?: 1
        } else 0
        val epTitle = _uiState.value.episodes
            .firstOrNull { it.seasonNumber == season && it.episodeNumber == episode }?.name
            ?.takeIf { it.isNotBlank() }
            ?: if (season == pendingSeason && episode == pendingEpisode) pendingEpisodeTitle else ""

        closePicker()
        launchJob?.cancel()
        launchJob = viewModelScope.launch {
            app.autoplayOrchestrator.launchManualFile(
                details = d,
                torrentTitle = torrent.title,
                torrentLink = link,
                torrentDetails = torrent.details,
                torrentHash = hash,
                files = files,
                selectedFile = file,
                ffprobe = torrent.ffprobe,
                season = season,
                episode = episode,
                episodeTitle = epTitle
            ).collect { st ->
                _uiState.update { it.copy(launchState = st) }
                if (st is LaunchState.FallbackManual) {
                    delay(900)
                    _uiState.update { it.copy(launchState = LaunchState.Idle) }
                }
            }
        }
    }

    fun imageUrl(path: String?, size: String = "w500"): String? =
        tmdb.imageUrlSync(path, size, _uiState.value.tmdbProxyUrl)
}
