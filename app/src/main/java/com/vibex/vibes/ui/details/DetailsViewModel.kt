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
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.domain.autoplay.NextEpisodeResolver
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val pickerEntries: List<TorrentPickerEntry> = emptyList(),
    val pickerEpisodeLabel: String? = null,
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
    private var observeJobs: List<Job> = emptyList()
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
            observeJobs.forEach { it.cancel() }
            observeJobs = listOf(
                viewModelScope.launch {
                    favoriteDao.observeIsFavorite(key).collect { fav ->
                        _uiState.update { it.copy(isFavorite = fav) }
                    }
                },
                viewModelScope.launch {
                    historyDao.observeByKey(key).collect { h ->
                        _uiState.update { it.copy(history = h) }
                    }
                },
                viewModelScope.launch {
                    episodeDao.observeForShow(key).collect { list ->
                        _uiState.update {
                            it.copy(episodeProgress = list.associateBy { ep -> ep.season to ep.episode })
                        }
                    }
                }
            )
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
            val history = _uiState.value.history ?: historyDao.getByKey(key)
            val epMap = if (details.isTv) {
                _uiState.value.episodeProgress.ifEmpty {
                    episodeDao.getForShow(key).associateBy { it.season to it.episode }
                }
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
                if (details.isTv && initialSeason > 0 && initialEpisode > 0) {
                    val epTitle = _uiState.value.episodes
                        .firstOrNull { it.seasonNumber == initialSeason && it.episodeNumber == initialEpisode }
                        ?.name.orEmpty()
                    playEpisode(initialSeason, initialEpisode, epTitle)
                } else {
                    playPrimary()
                }
            } else if (initialOpenPicker && !openPickerConsumed) {
                openPickerConsumed = true
                if (initialSeason > 0 && initialEpisode > 0) {
                    pendingSeason = initialSeason
                    pendingEpisode = initialEpisode
                }
                openPicker(initialSeason, initialEpisode)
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
        val watchedEpisodes = _uiState.value.episodeProgress.entries.asSequence()
            .filter { it.value.progressPercent >= PlaybackCompletion.WATCHED_PERCENT }
            .map { it.key }
            .toSet()
        return NextEpisodeResolver.nextEpisodeInTmdb(d, h.lastSeason, h.lastEpisode, watchedEpisodes)
            ?: (h.lastSeason to h.lastEpisode)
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
                    val prepared = if (st.cachedResults.isNotEmpty()) {
                        withContext(Dispatchers.Default) { TorrentPickerFilter.prepare(st.cachedResults) }
                    } else null
                    delay(1800)
                    _uiState.update {
                        it.copy(
                            launchState = LaunchState.Idle,
                            torrents = if (st.cachedResults.isNotEmpty()) st.cachedResults else it.torrents,
                            pickerEntries = prepared ?: it.pickerEntries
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
                    pickerEntries = emptyList(),
                    pickerEpisodeLabel = null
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
            app.torrServerManager.dropTorrentAsync(hashToDrop)
        }
        super.onCleared()
    }

    fun openPicker(season: Int = 0, episode: Int = 0) {
        val d = _uiState.value.details
        val epLabel: String? = if (d != null && d.isTv) {
            val target = if (season > 0 && episode > 0) {
                season to episode
            } else {
                resolveNextEpisode() ?: (1 to 1)
            }
            pendingSeason = target.first
            pendingEpisode = target.second
            pendingEpisodeTitle = _uiState.value.episodes
                .firstOrNull { it.seasonNumber == target.first && it.episodeNumber == target.second }?.name.orEmpty()
            FormatUtils.episodeCode(target.first, target.second)
        } else {
            pendingSeason = 0
            pendingEpisode = 0
            pendingEpisodeTitle = ""
            null
        }
        _uiState.update {
            it.copy(
                showPicker = true,
                pickerEpisodeLabel = epLabel,
                pickerError = null
            )
        }
        if (_uiState.value.torrents.isEmpty()) {
            searchTorrents()
        }
    }

    fun closePicker() {
        _uiState.update { it.copy(showPicker = false) }
    }

    private fun searchTorrents() {
        val d = _uiState.value.details ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingTorrents = true, pickerError = null) }
            val s = app.settingsRepository.current()
            val rawResults = jacRed.search(
                title = d.displayTitle,
                originalTitle = d.displayOriginalTitle,
                year = d.year.toIntOrNull() ?: 0,
                isSerial = d.isTv
            )
            val entries = withContext(Dispatchers.Default) {
                val analyzed = rawResults
                    .map(AutoplayRanker::analyze)
                    .filter { AutoplayRanker.matchesSettings(it, s.maxQuality, s.hdrEnabled) }
                    .sortedByDescending { it.seeds }
                TorrentPickerFilter.prepareAnalyzed(analyzed)
            }
            _uiState.update {
                it.copy(
                    isSearchingTorrents = false,
                    torrents = entries.map { e -> e.item },
                    pickerEntries = entries,
                    pickerError = if (entries.isEmpty()) "Подходящие источники не найдены" else null
                )
            }
        }
    }

    fun selectTorrent(item: JacRedResult) {
        val d = _uiState.value.details ?: return
        val pool = _uiState.value.torrents
        val preAnalyzed = _uiState.value.pickerEntries.map { it.analyzed }.takeIf { it.isNotEmpty() }
        val season: Int
        val episode: Int
        val epTitle: String
        if (d.isTv) {
            val target = if (pendingSeason > 0 && pendingEpisode > 0) {
                pendingSeason to pendingEpisode
            } else {
                resolveNextEpisode() ?: (1 to 1)
            }
            season = target.first
            episode = target.second
            epTitle = _uiState.value.episodes
                .firstOrNull { it.seasonNumber == season && it.episodeNumber == episode }?.name
                ?.takeIf { it.isNotBlank() }
                ?: if (season == pendingSeason && episode == pendingEpisode) pendingEpisodeTitle else ""
        } else {
            season = 0
            episode = 0
            epTitle = ""
        }

        closePicker()
        launchJob?.cancel()
        launchJob = viewModelScope.launch {
            app.autoplayOrchestrator.launchSelectedTorrent(
                details = d,
                selected = item,
                allPickerResults = pool,
                season = season,
                episode = episode,
                episodeTitle = epTitle,
                preAnalyzedPool = preAnalyzed
            ).collect { st ->
                _uiState.update { it.copy(launchState = st) }
                if (st is LaunchState.FallbackManual) {
                    val prepared = if (st.cachedResults.isNotEmpty()) {
                        withContext(Dispatchers.Default) { TorrentPickerFilter.prepare(st.cachedResults) }
                    } else null
                    delay(2200)
                    _uiState.update {
                        it.copy(
                            launchState = LaunchState.Idle,
                            torrents = if (st.cachedResults.isNotEmpty()) st.cachedResults else it.torrents,
                            pickerEntries = prepared ?: it.pickerEntries
                        )
                    }
                }
            }
        }
    }

    fun imageUrl(path: String?, size: String = "w500"): String? =
        tmdb.imageUrlSync(path, size, _uiState.value.tmdbProxyUrl)
}
