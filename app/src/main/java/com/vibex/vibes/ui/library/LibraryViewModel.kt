package com.vibex.vibes.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.db.FavoriteEntity
import com.vibex.vibes.data.db.WatchHistoryEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp

    val favorites: StateFlow<List<FavoriteEntity>> =
        app.database.favoriteDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val history: StateFlow<List<WatchHistoryEntity>> =
        app.database.watchHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val tmdbProxyUrl: StateFlow<String> =
        app.settingsRepository.settings
            .map { it.tmdbProxyUrl }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), "")

    fun imageUrl(path: String?, size: String = "w342"): String? =
        app.tmdbClient.imageUrlSync(path, size, tmdbProxyUrl.value)

    fun clearAllHistory() {
        viewModelScope.launch {
            app.database.clearAllHistory()
        }
    }

    fun deleteHistoryItem(mediaKey: String) {
        viewModelScope.launch {
            app.database.deleteHistoryItem(mediaKey)
        }
    }
}
