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

data class MediaRow(
    val id: String,
    val title: String,
    val items: List<TmdbItem>
)

data class CatalogState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedGenreId: Int = 0,
    val rows: List<MediaRow> = emptyList(),
    val tmdbProxyUrl: String = ""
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

    private val logoCache = LruCache<String, String>(100)
    private var loadedMode: String? = null
    private var loadedFilterMode: CatalogFilterMode? = null
    private var loadJob: Job? = null
    private var heroFocusJob: Job? = null
    private var logoFetchJob: Job? = null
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
    }

    fun load(mode: String, genreId: Int = 0, force: Boolean = false) {
        if (!force && loadedMode == mode && _catalogState.value.selectedGenreId == genreId && _catalogState.value.rows.isNotEmpty()) {
            return
        }
        loadedMode = mode
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _catalogState.update { it.copy(isLoading = true, error = null, selectedGenreId = genreId) }
            val currentSettings = app.settingsRepository.current()
            val proxy = currentSettings.tmdbProxyUrl
            val strict = currentSettings.catalogFilterMode == CatalogFilterMode.STRICT
            loadedFilterMode = currentSettings.catalogFilterMode

            val wave1 = when (mode) {
                "movie" -> loadMovieWave1(genreId, strict)
                "tv" -> loadSeriesWave1(genreId, strict)
                else -> loadHomeWave1(strict)
            }
            val loadWave2: suspend () -> List<MediaRow> = when (mode) {
                "movie" -> ({ loadMovieWave2(genreId, strict) })
                "tv" -> ({ loadSeriesWave2(genreId, strict) })
                else -> ({ loadHomeWave2(strict) })
            }

            val firstFiltered = wave1.filter { it.items.isNotEmpty() }
            if (firstFiltered.isNotEmpty()) {
                val firstHero = firstFiltered.firstOrNull()?.items?.firstOrNull { !it.backdropPath.isNullOrBlank() }
                    ?: firstFiltered.firstOrNull()?.items?.firstOrNull()
                _catalogState.update {
                    it.copy(
                        isLoading = false,
                        rows = firstFiltered,
                        tmdbProxyUrl = proxy,
                        error = null
                    )
                }
                if (firstHero != null) {
                    _heroState.value = HeroState(item = firstHero, logoUrl = cachedLogoOrNull(firstHero.mediaKey))
                    fetchLogoFor(firstHero)
                }
            }

            val restRows = if (firstFiltered.isNotEmpty()) {
                delay(180)
                if (loadedMode != mode || _catalogState.value.selectedGenreId != genreId) return@launch
                loadWave2().filter { it.items.isNotEmpty() }
            } else {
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
            if (firstFiltered.isEmpty()) {
                val firstHero = allRows.firstOrNull()?.items?.firstOrNull { !it.backdropPath.isNullOrBlank() }
                    ?: allRows.firstOrNull()?.items?.firstOrNull()
                if (firstHero != null) {
                    _heroState.value = HeroState(item = firstHero, logoUrl = cachedLogoOrNull(firstHero.mediaKey))
                    fetchLogoFor(firstHero)
                }
            }
        }
    }

    private suspend fun loadHomeWave1(strict: Boolean): List<MediaRow> = coroutineScope {
        val trending = async { tmdb.trendingAll(strict) }
        val freshMovies = async { tmdb.freshMovies(strict) }
        val freshSeries = async { tmdb.freshSeries(strict) }
        val hbo = async { tmdb.networkSeries("49|3186", 150, 7.0, strict) }

        val freshMixed = TmdbCatalogFilter.interleaveUnique(freshMovies.await(), freshSeries.await())

        listOf(
            MediaRow("trending", "В тренде сейчас", trending.await()),
            MediaRow("fresh", "Свежие новинки", freshMixed),
            MediaRow("hbo", "Хиты HBO и Max", hbo.await())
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

    private suspend fun loadMovieWave1(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) {
            val g1 = async { tmdb.discoverByGenre("movie", genreId, 1, strict) }
            val g2 = async { tmdb.discoverByGenre("movie", genreId, 2, strict) }
            val title = TmdbClient.MOVIE_GENRES.firstOrNull { it.first == genreId }?.second ?: "Фильмы"
            return@coroutineScope listOf(
                MediaRow("genre_1", "$title — Популярное", g1.await()),
                MediaRow("genre_2", "$title — Ещё", g2.await())
            )
        }
        val fresh = async { tmdb.freshMovies(strict) }
        val pop = async { tmdb.popularMovies(1, strict) }
        val top = async { tmdb.topRatedMovies(1, strict) }
        listOf(
            MediaRow("m_fresh", "Свежие новинки", fresh.await()),
            MediaRow("m_pop", "Популярные фильмы", pop.await()),
            MediaRow("m_top", "Топ рейтинга", top.await())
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

    private suspend fun loadSeriesWave1(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) {
            val g1 = async { tmdb.discoverByGenre("tv", genreId, 1, strict) }
            val g2 = async { tmdb.discoverByGenre("tv", genreId, 2, strict) }
            val title = TmdbClient.TV_GENRES.firstOrNull { it.first == genreId }?.second ?: "Сериалы"
            return@coroutineScope listOf(
                MediaRow("tv_genre_1", "$title — Популярное", g1.await()),
                MediaRow("tv_genre_2", "$title — Ещё", g2.await())
            )
        }
        val fresh = async { tmdb.freshSeries(strict) }
        val hbo = async { tmdb.networkSeries("49|3186", 150, 7.0, strict) }
        val apple = async { tmdb.networkSeries("2552", 100, 6.8, strict) }
        listOf(
            MediaRow("t_fresh", "Свежие новинки", fresh.await()),
            MediaRow("t_hbo", "Хиты HBO и Max", hbo.await()),
            MediaRow("t_apple", "Хиты Apple TV+", apple.await())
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

    private fun cachedLogoOrNull(key: String): String? =
        logoCache.get(key)?.ifEmpty { null }

    fun onItemFocused(item: TmdbItem) {
        if (_heroState.value.item?.mediaKey == item.mediaKey) return
        heroFocusJob?.cancel()
        logoFetchJob?.cancel()
        heroFocusJob = viewModelScope.launch {
            // Debounce hero backdrop + logo swap so rapid D-pad gliding stays silky-smooth
            delay(340)
            _heroState.value = HeroState(item = item, logoUrl = cachedLogoOrNull(item.mediaKey))
            fetchLogoFor(item)
        }
    }

    fun onContinueItemFocused(history: WatchHistoryEntity) {
        onItemFocused(
            TmdbItem(
                id = history.tmdbId,
                mediaType = history.mediaType,
                title = if (history.mediaType == "movie") history.title else null,
                name = if (history.mediaType == "tv") history.title else null,
                originalTitle = if (history.mediaType == "movie") history.originalTitle else null,
                originalName = if (history.mediaType == "tv") history.originalTitle else null,
                posterPath = history.posterPath,
                backdropPath = history.backdropPath,
                releaseDate = if (history.mediaType == "movie") history.year else null,
                firstAirDate = if (history.mediaType == "tv") history.year else null,
                voteAverage = history.rating
            )
        )
    }

    private fun fetchLogoFor(item: TmdbItem) {
        val key = item.mediaKey
        val cached = logoCache.get(key)
        if (cached != null) {
            _heroState.update {
                if (it.item?.mediaKey == key) it.copy(logoUrl = cached.ifEmpty { null }) else it
            }
            return
        }
        logoFetchJob?.cancel()
        logoFetchJob = viewModelScope.launch {
            val bestPath = tmdb.logoPath(item.resolvedMediaType, item.id)
            val logoUrl = bestPath?.let {
                tmdb.imageUrlSync(it, "w500", _catalogState.value.tmdbProxyUrl)
            }
            logoCache.put(key, logoUrl.orEmpty())
            _heroState.update {
                if (it.item?.mediaKey == key) it.copy(logoUrl = logoUrl) else it
            }
        }
    }

    fun imageUrl(path: String?, size: String = "w342"): String? =
        tmdb.imageUrlSync(path, size, _catalogState.value.tmdbProxyUrl)
}
