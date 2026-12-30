package com.vibex.vibes.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.SearchHistoryEntity
import com.vibex.vibes.data.tmdb.TmdbItem
import kotlinx.coroutines.Job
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

private val MULTI_SPACE_REGEX = Regex("\\s+")

internal fun normalizeSearchQueryForHistory(raw: String, minLength: Int): String? {
    val normalized = raw.trim().replace(MULTI_SPACE_REGEX, " ")
    return normalized.takeIf { it.length >= minLength }
}

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val results: List<TmdbItem> = emptyList(),
    val tmdbProxyUrl: String = ""
)

class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val tmdb = app.tmdbClient
    private val historyDao = app.database.searchHistoryDao()

    val recentQueries: StateFlow<List<SearchHistoryEntity>> =
        historyDao.observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            app.settingsRepository.settings
                .map { it.tmdbProxyUrl }
                .distinctUntilChanged()
                .collect { proxy ->
                    _uiState.update {
                        if (it.tmdbProxyUrl == proxy) it else it.copy(tmdbProxyUrl = proxy)
                    }
                }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(results = emptyList(), isLoading = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            _uiState.update { it.copy(isLoading = true) }
            val items = tmdb.searchMulti(trimmed)
            _uiState.update { it.copy(isLoading = false, results = items) }
        }
    }

    fun submitQuery(query: String) {
        val normalized = normalizeSearchQueryForHistory(query, minLength = 1) ?: return
        searchJob?.cancel()
        _uiState.update { it.copy(query = normalized, isLoading = true) }
        searchJob = viewModelScope.launch {
            val items = tmdb.searchMulti(normalized)
            _uiState.update { it.copy(isLoading = false, results = items) }
            historyDao.upsert(SearchHistoryEntity(query = normalized))
        }
    }

    fun onResultOpened() {
        val normalized = normalizeSearchQueryForHistory(_uiState.value.query, minLength = 2) ?: return
        viewModelScope.launch {
            historyDao.upsert(SearchHistoryEntity(query = normalized))
        }
    }

    fun clearHistory() {
        viewModelScope.launch { historyDao.clearAll() }
    }

    fun imageUrl(path: String?, size: String = "w342"): String? =
        tmdb.imageUrlSync(path, size, _uiState.value.tmdbProxyUrl)

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 380L
    }
}
