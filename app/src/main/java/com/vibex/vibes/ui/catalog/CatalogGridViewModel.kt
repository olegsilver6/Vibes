package com.vibex.vibes.ui.catalog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.CatalogFilterMode
import com.vibex.vibes.data.tmdb.TmdbItem
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogGridState(
    val items: List<TmdbItem> = emptyList(),
    val isInitialLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val loadedPages: Int = 0,
    val error: String? = null,
    val tmdbProxyUrl: String = ""
)

class CatalogGridViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val tmdb = app.tmdbClient

    private val _state = MutableStateFlow(CatalogGridState())
    val state: StateFlow<CatalogGridState> = _state.asStateFlow()

    private var loadedFeedKey: String? = null
    private var loadedFilterMode: CatalogFilterMode? = null
    private var initialJob: Job? = null
    private var loadMoreJob: Job? = null
    var lastFocusedKey: String? = null

    init {
        viewModelScope.launch {
            app.settingsRepository.settings
                .map { it.catalogFilterMode }
                .distinctUntilChanged()
                .collect { mode ->
                    val key = loadedFeedKey
                    if (key != null && loadedFilterMode != null && loadedFilterMode != mode) {
                        load(key, force = true)
                    }
                }
        }
        viewModelScope.launch {
            app.settingsRepository.settings
                .map { it.tmdbProxyUrl }
                .distinctUntilChanged()
                .collect { proxy ->
                    _state.update {
                        if (it.tmdbProxyUrl == proxy) it else it.copy(tmdbProxyUrl = proxy)
                    }
                }
        }
    }

    fun load(feedKey: String, force: Boolean = false) {
        if (!force && loadedFeedKey == feedKey && _state.value.items.isNotEmpty()) {
            return
        }
        loadedFeedKey = feedKey
        initialJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        if (force) lastFocusedKey = null

        initialJob = viewModelScope.launch {
            val currentSettings = app.settingsRepository.current()
            val strict = currentSettings.catalogFilterMode == CatalogFilterMode.STRICT
            val proxy = currentSettings.tmdbProxyUrl
            loadedFilterMode = currentSettings.catalogFilterMode

            _state.value = CatalogGridState(
                items = emptyList(),
                isInitialLoading = true,
                isLoadingMore = false,
                hasMore = true,
                loadedPages = 0,
                error = null,
                tmdbProxyUrl = proxy
            )

            val seen = HashSet<String>(64)
            val accumulated = ArrayList<TmdbItem>(40)
            var pagesLoaded = 0
            var hasMore = true

            val pageResults = coroutineScope {
                (1..INITIAL_PAGES).map { page ->
                    async { tmdb.fetchCatalogFeed(feedKey, page = page, strict = strict) }
                }.awaitAll()
            }
            if (loadedFeedKey != feedKey) return@launch

            for ((idx, fetched) in pageResults.withIndex()) {
                if (fetched.isEmpty()) {
                    hasMore = false
                    break
                }
                val addedCount = appendUnique(accumulated, seen, fetched)
                pagesLoaded = idx + 1
                if (addedCount == 0) {
                    hasMore = false
                    break
                }
            }

            if (loadedFeedKey != feedKey) return@launch
            _state.value = CatalogGridState(
                items = accumulated,
                isInitialLoading = false,
                isLoadingMore = false,
                hasMore = hasMore && pagesLoaded < MAX_GRID_PAGES,
                loadedPages = pagesLoaded,
                error = if (accumulated.isEmpty()) "Не удалось загрузить подборку" else null,
                tmdbProxyUrl = proxy
            )
        }
    }

    fun loadNextPage() {
        val feedKey = loadedFeedKey ?: return
        val snapshot = _state.value
        if (snapshot.isInitialLoading || snapshot.isLoadingMore || !snapshot.hasMore) return
        if (snapshot.loadedPages >= MAX_GRID_PAGES || loadMoreJob?.isActive == true) return

        val nextPage = snapshot.loadedPages + 1
        val strict = loadedFilterMode == CatalogFilterMode.STRICT
        _state.update { it.copy(isLoadingMore = true) }

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val fetched = tmdb.fetchCatalogFeed(feedKey, page = nextPage, strict = strict)
                if (loadedFeedKey != feedKey) return@launch
                _state.update { current ->
                    val seen = HashSet<String>(current.items.size * 2 + 1)
                    for (existing in current.items) seen.add(existing.mediaKey)
                    val added = fetched.filter { seen.add(it.mediaKey) }
                    current.copy(
                        items = if (added.isNotEmpty()) current.items + added else current.items,
                        isLoadingMore = false,
                        loadedPages = nextPage,
                        hasMore = added.isNotEmpty() && nextPage < MAX_GRID_PAGES
                    )
                }
            } finally {
                if (loadMoreJob === currentCoroutineContext()[Job]) {
                    loadMoreJob = null
                }
            }
        }
        loadMoreJob = job
        job.start()
    }

    private fun appendUnique(
        target: MutableList<TmdbItem>,
        seen: MutableSet<String>,
        incoming: List<TmdbItem>
    ): Int {
        var added = 0
        for (item in incoming) {
            if (seen.add(item.mediaKey)) {
                target.add(item)
                added++
            }
        }
        return added
    }

    fun imageUrl(path: String?, size: String = "w342"): String? =
        tmdb.imageUrlSync(path, size, _state.value.tmdbProxyUrl)

    companion object {
        const val INITIAL_PAGES = 2
        const val MAX_GRID_PAGES = 15
        const val PREFETCH_THRESHOLD = 10
    }
}
