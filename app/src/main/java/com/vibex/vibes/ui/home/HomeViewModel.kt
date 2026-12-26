package com.vibex.vibes.ui.home

import android.app.Application
import android.util.LruCache
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.settings.CatalogFilterMode
import com.vibex.vibes.data.tmdb.TmdbCatalogFilter
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MediaRow(
    val id: String,
    val title: String,
    val items: List<TmdbItem>
)

data class CatalogState(
    val isLoading: Boolean = true,
    val loadingStatus: String = "Подключение к TMDB…",
    val loadingDone: Int = 0,
    val loadingTotal: Int = 0,
    val error: String? = null,
    val selectedGenreId: Int = 0,
    val rows: List<MediaRow> = emptyList(),
    val tmdbProxyUrl: String = ""
)

private data class RowTask(
    val index: Int,
    val id: String,
    val title: String,
    val fetch: suspend () -> List<TmdbItem>
)

data class HeroState(
    val item: TmdbItem? = null,
    val logoUrl: String? = null
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val tmdb = app.tmdbClient

    val continueWatching: StateFlow<List<WatchHistoryEntity>> =
        app.database.watchHistoryDao().observeContinueWatching()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _catalogState = MutableStateFlow(CatalogState())
    val catalogState: StateFlow<CatalogState> = _catalogState.asStateFlow()

    private val _heroState = MutableStateFlow(HeroState())
    val heroState: StateFlow<HeroState> = _heroState.asStateFlow()

    private val overviewCache = LruCache<String, String>(100)
    private var loadedMode: String? = null
    private var loadedFilterMode: CatalogFilterMode? = null
    private var loadJob: Job? = null
    private var heroFocusJob: Job? = null
    private var logoFetchJob: Job? = null
    private var overviewFetchJob: Job? = null
    var lastFocusedKey: String? = null

    init {
        viewModelScope.launch {
            app.settingsRepository.settings
                .map { it.catalogFilterMode }
                .distinctUntilChanged()
                .collect { filterMode ->
                    val curMode = loadedMode
                    if (curMode != null && loadedFilterMode != null && loadedFilterMode != filterMode) {
                        load(curMode, _catalogState.value.selectedGenreId, force = true)
                    }
                }
        }
        viewModelScope.launch {
            app.settingsRepository.settings
                .map { it.tmdbProxyUrl }
                .distinctUntilChanged()
                .collect { proxy ->
                    _catalogState.update {
                        if (it.tmdbProxyUrl == proxy) it else it.copy(tmdbProxyUrl = proxy)
                    }
                }
        }
    }

    fun load(mode: String, genreId: Int = 0, force: Boolean = false) {
        if (!force && loadedMode == mode && _catalogState.value.selectedGenreId == genreId && _catalogState.value.rows.isNotEmpty()) {
            return
        }
        loadedMode = mode
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val currentSettings = app.settingsRepository.current()
            val proxy = currentSettings.tmdbProxyUrl
            val strict = currentSettings.catalogFilterMode == CatalogFilterMode.STRICT
            loadedFilterMode = currentSettings.catalogFilterMode

            val wave1Tasks = when (mode) {
                "movie" -> movieWave1Tasks(genreId, strict)
                "tv" -> seriesWave1Tasks(genreId, strict)
                else -> homeWave1Tasks(strict)
            }
            val loadWave2: suspend () -> List<MediaRow> = when (mode) {
                "movie" -> ({ loadMovieWave2(genreId, strict) })
                "tv" -> ({ loadSeriesWave2(genreId, strict) })
                else -> ({ loadHomeWave2(strict) })
            }

            val total = wave1Tasks.size
            _catalogState.value = CatalogState(
                isLoading = true,
                loadingStatus = "Подключение к TMDB…",
                loadingDone = 0,
                loadingTotal = total,
                selectedGenreId = genreId,
                rows = emptyList(),
                tmdbProxyUrl = proxy,
                error = null
            )

            val mutex = Mutex()
            val completedByIndex = mutableMapOf<Int, MediaRow>()
            var completedCount = 0

            coroutineScope {
                wave1Tasks.forEach { task ->
                    launch {
                        val items = task.fetch()
                        if (loadedMode != mode || _catalogState.value.selectedGenreId != genreId) return@launch
                        var heroToLoad: TmdbItem? = null
                        mutex.withLock {
                            completedCount++
                            if (items.isNotEmpty()) {
                                completedByIndex[task.index] = MediaRow(task.id, task.title, items)
                            }
                            val orderedRows = completedByIndex.toSortedMap().values.toList()
                            if (orderedRows.isNotEmpty()) {
                                _catalogState.update {
                                    it.copy(
                                        isLoading = false,
                                        loadingDone = completedCount,
                                        loadingTotal = total,
                                        rows = orderedRows,
                                        tmdbProxyUrl = proxy,
                                        error = null
                                    )
                                }
                                if (_heroState.value.item == null) {
                                    val firstHero = orderedRows.firstOrNull()?.items?.firstOrNull { !it.backdropPath.isNullOrBlank() }
                                        ?: orderedRows.firstOrNull()?.items?.firstOrNull()
                                    if (firstHero != null) {
                                        _heroState.value = HeroState(item = firstHero, logoUrl = cachedLogoUrlOrNull(firstHero))
                                        heroToLoad = firstHero
                                    }
                                }
                            } else {
                                _catalogState.update {
                                    it.copy(
                                        loadingStatus = "Загрузка подборок ($completedCount/$total)…",
                                        loadingDone = completedCount,
                                        loadingTotal = total
                                    )
                                }
                            }
                        }
                        heroToLoad?.let {
                            fetchLogoFor(it)
                            fetchOverviewIfNeeded(it)
                        }
                    }
                }
            }

            if (loadedMode != mode || _catalogState.value.selectedGenreId != genreId) return@launch

            val firstFiltered = completedByIndex.toSortedMap().values.toList()
            val restRows = if (firstFiltered.isNotEmpty()) {
                delay(180)
                if (loadedMode != mode || _catalogState.value.selectedGenreId != genreId) return@launch
                loadWave2().filter { it.items.isNotEmpty() }
            } else {
                _catalogState.update {
                    it.copy(loadingStatus = "Загрузка дополнительных подборок…")
                }
                loadWave2().filter { it.items.isNotEmpty() }
            }

            val allRows = firstFiltered + restRows
            if (loadedMode != mode || _catalogState.value.selectedGenreId != genreId) return@launch
            _catalogState.update {
                it.copy(
                    isLoading = false,
                    rows = allRows,
                    tmdbProxyUrl = proxy,
                    error = if (allRows.isEmpty()) "Не удалось загрузить каталог TMDB" else null
                )
            }
            if (_heroState.value.item == null) {
                val firstHero = allRows.firstOrNull()?.items?.firstOrNull { !it.backdropPath.isNullOrBlank() }
                    ?: allRows.firstOrNull()?.items?.firstOrNull()
                if (firstHero != null) {
                    _heroState.value = HeroState(item = firstHero, logoUrl = cachedLogoUrlOrNull(firstHero))
                    fetchLogoFor(firstHero)
                    fetchOverviewIfNeeded(firstHero)
                }
            }
        }
    }

    private fun homeWave1Tasks(strict: Boolean): List<RowTask> = listOf(
        RowTask(0, "trending", "В тренде сейчас") { tmdb.trendingAll(strict) },
        RowTask(1, "fresh", "Свежие новинки") {
            coroutineScope {
                val freshMovies = async { tmdb.freshMovies(strict) }
                val freshSeries = async { tmdb.freshSeries(strict) }
                TmdbCatalogFilter.interleaveUnique(freshMovies.await(), freshSeries.await())
            }
        },
        RowTask(2, "hbo", "Хиты HBO и Max") { tmdb.networkSeries("49|3186", 150, 7.0, strict) }
    )

    private fun movieWave1Tasks(genreId: Int, strict: Boolean): List<RowTask> {
        if (genreId != 0) {
            val title = TmdbClient.MOVIE_GENRES.firstOrNull { it.first == genreId }?.second ?: "Фильмы"
            return listOf(
                RowTask(0, "genre_1", "$title — Популярное") { tmdb.discoverByGenre("movie", genreId, 1, strict) },
                RowTask(1, "genre_2", "$title — Ещё") { tmdb.discoverByGenre("movie", genreId, 2, strict) }
            )
        }
        return listOf(
            RowTask(0, "m_fresh", "Свежие новинки") { tmdb.freshMovies(strict) },
            RowTask(1, "m_pop", "Популярные фильмы") { tmdb.popularMovies(1, strict) },
            RowTask(2, "m_top", "Топ рейтинга") { tmdb.topRatedMovies(1, strict) }
        )
    }

    private fun seriesWave1Tasks(genreId: Int, strict: Boolean): List<RowTask> {
        if (genreId != 0) {
            val title = TmdbClient.TV_GENRES.firstOrNull { it.first == genreId }?.second ?: "Сериалы"
            return listOf(
                RowTask(0, "tv_genre_1", "$title — Популярное") { tmdb.discoverByGenre("tv", genreId, 1, strict) },
                RowTask(1, "tv_genre_2", "$title — Ещё") { tmdb.discoverByGenre("tv", genreId, 2, strict) }
            )
        }
        return listOf(
            RowTask(0, "t_fresh", "Свежие новинки") { tmdb.freshSeries(strict) },
            RowTask(1, "t_hbo", "Хиты HBO и Max") { tmdb.networkSeries("49|3186", 150, 7.0, strict) },
            RowTask(2, "t_apple", "Хиты Apple TV+") { tmdb.networkSeries("2552", 100, 6.8, strict) }
        )
    }

    private suspend fun loadHomeWave2(strict: Boolean): List<MediaRow> = coroutineScope {
        val apple = async { tmdb.networkSeries("2552", 100, 6.8, strict) }
        val netflix = async { tmdb.networkSeries("213", 300, 7.0, strict, includeKorean = true) }
        val popMovies = async { tmdb.popularMovies(1, strict) }
        val popSeries = async { tmdb.popularSeries(1, strict) }
        val topMovies = async { tmdb.topRatedMovies(1, strict) }
        val topSeries = async { tmdb.topRatedSeries(1, strict) }
        val animation = async { tmdb.animationMovies(1, strict) }

        listOf(
            MediaRow("apple", "Хиты Apple TV+", apple.await()),
            MediaRow("netflix", "Хиты Netflix", netflix.await()),
            MediaRow("pop_movies", "Популярные фильмы", popMovies.await()),
            MediaRow("pop_series", "Популярные сериалы", popSeries.await()),
            MediaRow("top_movies", "Лучшие фильмы", topMovies.await()),
            MediaRow("top_series", "Лучшие сериалы", topSeries.await()),
            MediaRow("animation", "Анимация", animation.await())
        )
    }

    private suspend fun loadMovieWave2(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) return@coroutineScope emptyList()
        val scifi = async { tmdb.discoverByGenre("movie", 878, 1, strict) }
        val thriller = async { tmdb.discoverByGenre("movie", 53, 1, strict) }
        val animation = async { tmdb.animationMovies(1, strict) }
        listOf(
            MediaRow("m_scifi", "Фантастика", scifi.await()),
            MediaRow("m_thriller", "Триллеры", thriller.await()),
            MediaRow("m_anim", "Анимация", animation.await())
        )
    }

    private suspend fun loadSeriesWave2(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) return@coroutineScope emptyList()
        val netflix = async { tmdb.networkSeries("213", 300, 7.0, strict, includeKorean = true) }
        val pop = async { tmdb.popularSeries(1, strict) }
        val top = async { tmdb.topRatedSeries(1, strict) }
        listOf(
            MediaRow("t_netflix", "Хиты Netflix", netflix.await()),
            MediaRow("t_pop", "Популярные сериалы", pop.await()),
            MediaRow("t_top", "Топ рейтинга", top.await())
        )
    }

    private fun cachedLogoUrlOrNull(item: TmdbItem): String? =
        tmdb.cachedLogoPath(item.resolvedMediaType, item.id)?.let {
            tmdb.imageUrlSync(it, "w500", _catalogState.value.tmdbProxyUrl)
        }

    private fun cachedOverviewOrNull(key: String): String? =
        overviewCache.get(key)?.ifEmpty { null }

    fun onItemFocused(item: TmdbItem) {
        if (_heroState.value.item?.mediaKey == item.mediaKey) return
        heroFocusJob?.cancel()
        logoFetchJob?.cancel()
        overviewFetchJob?.cancel()
        heroFocusJob = viewModelScope.launch {
            // Debounce hero backdrop + logo swap so rapid D-pad gliding stays silky-smooth
            delay(340)
            val resolvedItem = if (item.overview.isNullOrBlank()) {
                val cached = cachedOverviewOrNull(item.mediaKey)
                if (cached != null) item.copy(overview = cached) else item
            } else {
                overviewCache.put(item.mediaKey, item.overview)
                item
            }
            _heroState.value = HeroState(item = resolvedItem, logoUrl = cachedLogoUrlOrNull(resolvedItem))
            fetchLogoFor(resolvedItem)
            fetchOverviewIfNeeded(resolvedItem)
        }
    }

    fun onContinueItemFocused(history: WatchHistoryEntity) {
        val existingOverview = cachedOverviewOrNull(history.mediaKey)
            ?: _catalogState.value.rows.asSequence()
                .flatMap { it.items.asSequence() }
                .firstOrNull { it.mediaKey == history.mediaKey }
                ?.overview
                ?.takeIf { it.isNotBlank() }
        onItemFocused(
            TmdbItem(
                id = history.tmdbId,
                mediaType = history.mediaType,
                title = if (history.mediaType == "movie") history.title else null,
                name = if (history.mediaType == "tv") history.title else null,
                originalTitle = if (history.mediaType == "movie") history.originalTitle else null,
                originalName = if (history.mediaType == "tv") history.originalTitle else null,
                overview = existingOverview,
                posterPath = history.posterPath,
                backdropPath = history.backdropPath,
                releaseDate = if (history.mediaType == "movie") history.year else null,
                firstAirDate = if (history.mediaType == "tv") history.year else null,
                voteAverage = history.rating
            )
        )
    }

    private fun fetchOverviewIfNeeded(item: TmdbItem) {
        val key = item.mediaKey
        if (!item.overview.isNullOrBlank()) {
            overviewCache.put(key, item.overview)
            return
        }
        val cached = overviewCache.get(key)
        if (cached != null) {
            if (cached.isNotEmpty()) {
                _heroState.update {
                    if (it.item?.mediaKey == key && it.item.overview.isNullOrBlank()) {
                        it.copy(item = it.item.copy(overview = cached))
                    } else it
                }
            }
            return
        }
        overviewFetchJob?.cancel()
        overviewFetchJob = viewModelScope.launch {
            val overview = tmdb.details(item.resolvedMediaType, item.id)?.overview.orEmpty()
            overviewCache.put(key, overview)
            if (overview.isNotBlank()) {
                _heroState.update {
                    if (it.item?.mediaKey == key) {
                        it.copy(item = it.item.copy(overview = overview))
                    } else it
                }
            }
        }
    }

    private fun fetchLogoFor(item: TmdbItem) {
        val key = item.mediaKey
        val cachedUrl = cachedLogoUrlOrNull(item)
        if (cachedUrl != null) {
            _heroState.update {
                if (it.item?.mediaKey == key) it.copy(logoUrl = cachedUrl) else it
            }
            return
        }
        logoFetchJob?.cancel()
        logoFetchJob = viewModelScope.launch {
            val bestPath = tmdb.logoPath(item.resolvedMediaType, item.id)
            val logoUrl = bestPath?.let {
                tmdb.imageUrlSync(it, "w500", _catalogState.value.tmdbProxyUrl)
            }
            _heroState.update {
                if (it.item?.mediaKey == key) it.copy(logoUrl = logoUrl) else it
            }
        }
    }

    fun imageUrl(path: String?, size: String = "w342"): String? =
        tmdb.imageUrlSync(path, size, _catalogState.value.tmdbProxyUrl)
}
