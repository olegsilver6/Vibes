package com.vibex.vibes.ui.home

import android.app.Application
import android.util.LruCache
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.settings.CatalogFilterMode
import com.vibex.vibes.data.tmdb.CatalogFeeds
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbItem
import com.vibex.vibes.domain.autoplay.ContinueWatchingItem
import com.vibex.vibes.domain.autoplay.ContinueWatchingResolver
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MediaRow(
    val id: String,
    val title: String,
    val feedKey: String,
    val items: List<TmdbItem>,
    val loadedPages: Int = 1,
    val isLoadingMore: Boolean = false,
    val hasMorePages: Boolean = true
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
    val feedKey: String,
    val fetch: suspend () -> List<TmdbItem>
)

data class HeroState(
    val item: TmdbItem? = null,
    val logoUrl: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val tmdb = app.tmdbClient

    private val continueRefreshTick = MutableStateFlow(0L)

    val continueWatching: StateFlow<List<ContinueWatchingItem>> =
        combine(
            app.database.watchHistoryDao().observeContinueWatching(PlaybackCompletion.MOVIE_WATCHED_PERCENT),
            continueRefreshTick
        ) { candidates, _ -> candidates }
            .flatMapLatest { candidates ->
                val tvKeys = candidates.asSequence()
                    .filter { it.mediaType == "tv" }
                    .map { it.mediaKey }
                    .toList()
                val watchedFlow = if (tvKeys.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    app.database.episodeProgressDao()
                        .observeWatchedForShows(tvKeys, PlaybackCompletion.WATCHED_PERCENT)
                }
                watchedFlow.transformLatest { watchedList ->
                    val watchedByShow = HashMap<String, MutableSet<Pair<Int, Int>>>()
                    for (ep in watchedList) {
                        watchedByShow.getOrPut(ep.mediaKey) { HashSet() }
                            .add(ep.season to ep.episode)
                    }
                    val cachedAirMap = HashMap<Int, com.vibex.vibes.data.tmdb.TmdbTvAirStatus?>()
                    for (item in candidates) {
                        if (item.mediaType == "tv" && item.tmdbId !in cachedAirMap) {
                            cachedAirMap[item.tmdbId] = tmdb.cachedTvAirStatus(item.tmdbId)
                        }
                    }
                    val initial = candidates.mapNotNull { item ->
                        ContinueWatchingResolver.resolveItem(
                            history = item,
                            watchedEpisodes = watchedByShow[item.mediaKey].orEmpty(),
                            airStatus = cachedAirMap[item.tmdbId]
                        )
                    }
                    emit(initial)

                    val needFetchIds = candidates.asSequence()
                        .filter {
                            ContinueWatchingResolver.needsAirStatusCheck(it, watchedByShow[it.mediaKey].orEmpty()) &&
                                cachedAirMap[it.tmdbId] == null
                        }
                        .map { it.tmdbId }
                        .distinct()
                        .toList()
                    if (needFetchIds.isNotEmpty()) {
                        val fetched = coroutineScope {
                            needFetchIds.map { id -> async { id to tmdb.tvAirStatus(id) } }.awaitAll()
                        }
                        val fullAirMap = HashMap(cachedAirMap)
                        for ((id, status) in fetched) {
                            fullAirMap[id] = status
                        }
                        val resolved = candidates.mapNotNull { item ->
                            ContinueWatchingResolver.resolveItem(
                                history = item,
                                watchedEpisodes = watchedByShow[item.mediaKey].orEmpty(),
                                airStatus = fullAirMap[item.tmdbId]
                            )
                        }
                        if (resolved != initial) {
                            emit(resolved)
                        }
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshContinueWatching() {
        continueRefreshTick.value = continueRefreshTick.value + 1L
    }

    private val _catalogState = MutableStateFlow(CatalogState())
    val catalogState: StateFlow<CatalogState> = _catalogState.asStateFlow()

    private val _heroState = MutableStateFlow(HeroState())
    val heroState: StateFlow<HeroState> = _heroState.asStateFlow()

    private val overviewCache = LruCache<String, String>(100)
    private var loadedMode: String? = null
    private var loadedFilterMode: CatalogFilterMode? = null
    private var loadJob: Job? = null
    private val rowPageJobs = mutableMapOf<String, Job>()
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
        if (mode == "home") {
            refreshContinueWatching()
        }
        if (!force && loadedMode == mode && _catalogState.value.selectedGenreId == genreId && _catalogState.value.rows.isNotEmpty()) {
            return
        }
        loadedMode = mode
        loadJob?.cancel()
        rowPageJobs.values.forEach { it.cancel() }
        rowPageJobs.clear()
        loadJob = viewModelScope.launch {
            val currentSettings = app.settingsRepository.current()
            val proxy = currentSettings.tmdbProxyUrl
            val strict = currentSettings.catalogFilterMode == CatalogFilterMode.STRICT
            loadedFilterMode = currentSettings.catalogFilterMode

            val wave1Tasks = when (mode) {
                "movie" -> movieWave1Tasks(genreId, strict)
                "tv" -> seriesWave1Tasks(genreId, strict)
                "documentary" -> documentaryWave1Tasks(genreId, strict)
                "animation" -> animationWave1Tasks(genreId, strict)
                else -> homeWave1Tasks(strict)
            }
            val loadWave2: suspend () -> List<MediaRow> = when (mode) {
                "movie" -> ({ loadMovieWave2(genreId, strict) })
                "tv" -> ({ loadSeriesWave2(genreId, strict) })
                "documentary" -> ({ loadDocumentaryWave2(genreId, strict) })
                "animation" -> ({ loadAnimationWave2(genreId, strict) })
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
                                completedByIndex[task.index] = MediaRow(
                                    id = task.id,
                                    title = task.title,
                                    feedKey = task.feedKey,
                                    items = items
                                )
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
                delay(WAVE2_START_DELAY_MS)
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

    private fun feedRowTask(index: Int, id: String, title: String, feedKey: String, strict: Boolean): RowTask =
        RowTask(index, id, title, feedKey) { tmdb.fetchCatalogFeed(feedKey, page = 1, strict = strict) }

    private suspend fun fetchFeedRow(id: String, title: String, feedKey: String, strict: Boolean): MediaRow =
        MediaRow(
            id = id,
            title = title,
            feedKey = feedKey,
            items = tmdb.fetchCatalogFeed(feedKey, page = 1, strict = strict)
        )

    private fun homeWave1Tasks(strict: Boolean): List<RowTask> = listOf(
        feedRowTask(0, "trending", "В тренде сейчас", CatalogFeeds.TRENDING, strict),
        feedRowTask(1, "fresh", "Свежие новинки", CatalogFeeds.FRESH_ALL, strict),
        feedRowTask(2, "hbo", "Хиты HBO и Max", CatalogFeeds.NETWORK_HBO, strict)
    )

    private fun movieWave1Tasks(genreId: Int, strict: Boolean): List<RowTask> {
        if (genreId != 0) {
            val title = TmdbClient.MOVIE_GENRES.firstOrNull { it.first == genreId }?.second ?: "Фильмы"
            return listOf(
                feedRowTask(0, "genre_1", "$title — Популярное", CatalogFeeds.movieGenre(genreId), strict)
            )
        }
        return listOf(
            feedRowTask(0, "m_fresh", "Свежие новинки", CatalogFeeds.FRESH_MOVIES, strict),
            feedRowTask(1, "m_pop", "Популярные фильмы", CatalogFeeds.POPULAR_MOVIES, strict),
            feedRowTask(2, "m_top", "Топ рейтинга", CatalogFeeds.TOP_MOVIES, strict)
        )
    }

    private fun seriesWave1Tasks(genreId: Int, strict: Boolean): List<RowTask> {
        if (genreId != 0) {
            val title = TmdbClient.TV_GENRES.firstOrNull { it.first == genreId }?.second ?: "Сериалы"
            return listOf(
                feedRowTask(0, "tv_genre_1", "$title — Популярное", CatalogFeeds.tvGenre(genreId), strict)
            )
        }
        return listOf(
            feedRowTask(0, "t_fresh", "Свежие новинки", CatalogFeeds.FRESH_SERIES, strict),
            feedRowTask(1, "t_hbo", "Хиты HBO и Max", CatalogFeeds.NETWORK_HBO, strict),
            feedRowTask(2, "t_apple", "Хиты Apple TV+", CatalogFeeds.NETWORK_APPLE, strict)
        )
    }

    private suspend fun loadHomeWave2(strict: Boolean): List<MediaRow> = coroutineScope {
        val apple = async { fetchFeedRow("apple", "Хиты Apple TV+", CatalogFeeds.NETWORK_APPLE, strict) }
        val netflix = async { fetchFeedRow("netflix", "Хиты Netflix", CatalogFeeds.NETWORK_NETFLIX, strict) }
        val popMovies = async { fetchFeedRow("pop_movies", "Популярные фильмы", CatalogFeeds.POPULAR_MOVIES, strict) }
        val popSeries = async { fetchFeedRow("pop_series", "Популярные сериалы", CatalogFeeds.POPULAR_SERIES, strict) }
        val topMovies = async { fetchFeedRow("top_movies", "Лучшие фильмы", CatalogFeeds.TOP_MOVIES, strict) }
        val topSeries = async { fetchFeedRow("top_series", "Лучшие сериалы", CatalogFeeds.TOP_SERIES, strict) }
        val animation = async { fetchFeedRow("animation", "Анимация", CatalogFeeds.ANIMATION_ALL, strict) }
        val documentary = async { fetchFeedRow("documentary", "Документальные", CatalogFeeds.DOCUMENTARY_ALL, strict) }

        listOf(
            apple.await(),
            netflix.await(),
            popMovies.await(),
            popSeries.await(),
            topMovies.await(),
            topSeries.await(),
            animation.await(),
            documentary.await()
        )
    }

    private suspend fun loadMovieWave2(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) return@coroutineScope emptyList()
        val scifi = async { fetchFeedRow("m_scifi", "Фантастика", CatalogFeeds.movieGenre(878), strict) }
        val thriller = async { fetchFeedRow("m_thriller", "Триллеры", CatalogFeeds.movieGenre(53), strict) }
        val animation = async { fetchFeedRow("m_anim", "Анимация", CatalogFeeds.ANIMATION_MOVIES, strict) }
        listOf(
            scifi.await(),
            thriller.await(),
            animation.await()
        )
    }

    private suspend fun loadSeriesWave2(genreId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (genreId != 0) return@coroutineScope emptyList()
        val netflix = async { fetchFeedRow("t_netflix", "Хиты Netflix", CatalogFeeds.NETWORK_NETFLIX, strict) }
        val pop = async { fetchFeedRow("t_pop", "Популярные сериалы", CatalogFeeds.POPULAR_SERIES, strict) }
        val top = async { fetchFeedRow("t_top", "Топ рейтинга", CatalogFeeds.TOP_SERIES, strict) }
        listOf(
            netflix.await(),
            pop.await(),
            top.await()
        )
    }

    private fun documentaryWave1Tasks(topicId: Int, strict: Boolean): List<RowTask> {
        if (topicId != 0) {
            val title = CatalogFeeds.DOC_TOPICS.firstOrNull { it.first == topicId }?.second ?: "Документальное"
            return listOf(
                feedRowTask(0, "doc_t_m_$topicId", "$title — Фильмы", CatalogFeeds.docTopicMovies(topicId), strict),
                feedRowTask(1, "doc_t_s_$topicId", "$title — Сериалы", CatalogFeeds.docTopicSeries(topicId), strict)
            )
        }
        return listOf(
            feedRowTask(0, "doc_fresh", "Свежие новинки", CatalogFeeds.DOC_FRESH_ALL, strict),
            feedRowTask(1, "doc_pop", "Популярные", CatalogFeeds.DOCUMENTARY_ALL, strict),
            feedRowTask(2, "doc_nature", "Природа и животные", CatalogFeeds.docTopicAll(1), strict)
        )
    }

    private suspend fun loadDocumentaryWave2(topicId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (topicId != 0) return@coroutineScope emptyList()
        val space = async { fetchFeedRow("doc_space", "Космос и Вселенная", CatalogFeeds.docTopicAll(2), strict) }
        val science = async { fetchFeedRow("doc_science", "Наука и технологии", CatalogFeeds.docTopicAll(3), strict) }
        val history = async { fetchFeedRow("doc_history", "История", CatalogFeeds.docTopicAll(4), strict) }
        val crime = async { fetchFeedRow("doc_crime", "Криминал (True Crime)", CatalogFeeds.docTopicAll(5), strict) }
        val top = async { fetchFeedRow("doc_top", "Топ рейтинга", CatalogFeeds.DOC_TOP_ALL, strict) }
        listOf(
            space.await(),
            science.await(),
            history.await(),
            crime.await(),
            top.await()
        )
    }

    private fun animationWave1Tasks(topicId: Int, strict: Boolean): List<RowTask> = when (topicId) {
        0 -> listOf(
            feedRowTask(0, "anim_fresh", "Свежие новинки", CatalogFeeds.ANIM_FRESH_ALL, strict),
            feedRowTask(1, "anim_pop_m", "Популярные мультфильмы", CatalogFeeds.ANIMATION_MOVIES, strict),
            feedRowTask(2, "anim_pop_t", "Популярные мультсериалы", CatalogFeeds.ANIM_SERIES, strict)
        )
        1 -> listOf(
            feedRowTask(0, "anim_m_pop", "Мультфильмы — Популярное", CatalogFeeds.ANIMATION_MOVIES, strict),
            feedRowTask(1, "anim_m_top", "Мультфильмы — Топ рейтинга", CatalogFeeds.ANIM_TOP_MOVIES, strict)
        )
        2 -> listOf(
            feedRowTask(0, "anim_t_pop", "Мультсериалы — Популярное", CatalogFeeds.ANIM_SERIES, strict),
            feedRowTask(1, "anim_t_top", "Мультсериалы — Топ рейтинга", CatalogFeeds.ANIM_TOP_SERIES, strict)
        )
        3 -> listOf(
            feedRowTask(0, "anim_anime_m", "Аниме — Фильмы", CatalogFeeds.ANIM_ANIME_MOVIES, strict),
            feedRowTask(1, "anim_anime_t", "Аниме — Сериалы", CatalogFeeds.ANIM_ANIME_SERIES, strict)
        )
        4 -> listOf(
            feedRowTask(0, "anim_kids_m", "Детские — Фильмы", CatalogFeeds.ANIM_KIDS_MOVIES, strict),
            feedRowTask(1, "anim_kids_t", "Детские — Сериалы", CatalogFeeds.ANIM_KIDS_SERIES, strict)
        )
        else -> {
            val title = CatalogFeeds.ANIMATION_TOPICS.firstOrNull { it.first == topicId }?.second ?: "Анимация"
            listOf(
                feedRowTask(0, "anim_tp_m_$topicId", "$title — Фильмы", CatalogFeeds.animTopicMovies(topicId), strict),
                feedRowTask(1, "anim_tp_t_$topicId", "$title — Сериалы", CatalogFeeds.animTopicSeries(topicId), strict)
            )
        }
    }

    private suspend fun loadAnimationWave2(topicId: Int, strict: Boolean): List<MediaRow> = coroutineScope {
        if (topicId != 0) return@coroutineScope emptyList()
        val animeMovies = async { fetchFeedRow("anim_anime_m", "Аниме — Фильмы", CatalogFeeds.ANIM_ANIME_MOVIES, strict) }
        val animeSeries = async { fetchFeedRow("anim_anime_t", "Аниме — Сериалы", CatalogFeeds.ANIM_ANIME_SERIES, strict) }
        val kids = async { fetchFeedRow("anim_kids", "Детские", CatalogFeeds.ANIM_KIDS_ALL, strict) }
        val comedySeries = async { fetchFeedRow("anim_comedy_t", "Комедийные мультсериалы", CatalogFeeds.ANIM_COMEDY_SERIES, strict) }
        val familyMovies = async { fetchFeedRow("anim_family_m", "Семейные мультфильмы", CatalogFeeds.ANIM_FAMILY_MOVIES, strict) }
        val top = async { fetchFeedRow("anim_top", "Топ рейтинга", CatalogFeeds.ANIM_TOP_ALL, strict) }
        listOf(
            animeMovies.await(),
            animeSeries.await(),
            kids.await(),
            comedySeries.await(),
            familyMovies.await(),
            top.await()
        )
    }

    fun loadNextPageForRow(rowId: String) {
        if (rowPageJobs[rowId]?.isActive == true) return
        val row = _catalogState.value.rows.firstOrNull { it.id == rowId } ?: return
        if (row.loadedPages >= MAX_CAROUSEL_PAGES || row.isLoadingMore || !row.hasMorePages) return

        val nextPage = row.loadedPages + 1
        val reqMode = loadedMode
        val reqGenre = _catalogState.value.selectedGenreId
        val strict = loadedFilterMode == CatalogFilterMode.STRICT

        _catalogState.update { state ->
            state.copy(
                rows = state.rows.map { r ->
                    if (r.id == rowId) r.copy(isLoadingMore = true) else r
                }
            )
        }

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val fetched = tmdb.fetchCatalogFeed(row.feedKey, page = nextPage, strict = strict)
                if (loadedMode != reqMode || _catalogState.value.selectedGenreId != reqGenre) return@launch
                _catalogState.update { state ->
                    state.copy(
                        rows = state.rows.map { r ->
                            if (r.id != rowId) r
                            else {
                                val seen = HashSet<String>(r.items.size * 2 + 1)
                                for (existing in r.items) seen.add(existing.mediaKey)
                                val added = fetched.filter { seen.add(it.mediaKey) }
                                r.copy(
                                    items = if (added.isNotEmpty()) r.items + added else r.items,
                                    loadedPages = nextPage,
                                    isLoadingMore = false,
                                    hasMorePages = added.isNotEmpty()
                                )
                            }
                        }
                    )
                }
            } finally {
                if (rowPageJobs[rowId] === currentCoroutineContext()[Job]) {
                    rowPageJobs.remove(rowId)
                }
            }
        }
        rowPageJobs[rowId] = job
        job.start()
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
            delay(HERO_FOCUS_DEBOUNCE_MS)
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

    companion object {
        const val MAX_CAROUSEL_PAGES = 2
        const val CAROUSEL_PREFETCH_THRESHOLD = 5
        private const val WAVE2_START_DELAY_MS = 180L
        private const val HERO_FOCUS_DEBOUNCE_MS = 340L
    }
}
