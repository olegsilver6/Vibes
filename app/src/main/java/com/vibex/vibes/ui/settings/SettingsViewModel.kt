package com.vibex.vibes.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.AudioPreference
import com.vibex.vibes.data.settings.CatalogFilterMode
import com.vibex.vibes.data.settings.SubtitleColor
import com.vibex.vibes.data.settings.SubtitleSize
import com.vibex.vibes.data.settings.TorrServerMode
import com.vibex.vibes.data.settings.TorrentSizePreset
import com.vibex.vibes.data.update.UpdateReleaseInfo
import com.vibex.vibes.data.update.UpdateState
import com.vibex.vibes.torrserver.TorrServerState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VibesApp
    private val repo = app.settingsRepository
    private val tsManager = app.torrServerManager

    val settings: StateFlow<AppSettings> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val torrServerState: StateFlow<TorrServerState> = tsManager.state
    val updateState: StateFlow<UpdateState> = app.appUpdateManager.state

    fun setMaxQuality(quality: Int) {
        viewModelScope.launch { repo.setMaxQuality(quality) }
    }

    fun setHdrEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.setHdrEnabled(enabled) }
    }

    fun setTorrentSizePreset(preset: TorrentSizePreset) {
        viewModelScope.launch { repo.setTorrentSizePreset(preset) }
    }

    fun setAudioPreference(pref: AudioPreference) {
        viewModelScope.launch { repo.setAudioPreference(pref) }
    }

    fun setTorrServerMode(mode: TorrServerMode) {
        viewModelScope.launch {
            repo.setTorrServerMode(mode)
            tsManager.syncWithSettings()
        }
    }

    fun saveAndTestExternalTorrServer(url: String, user: String, pass: String) {
        viewModelScope.launch {
            repo.setTorrServerExternalConfig(url, user, pass)
            tsManager.testExternalConnection()
        }
    }

    fun setSubtitleSize(size: SubtitleSize) {
        viewModelScope.launch { repo.setSubtitleSize(size) }
    }

    fun setSubtitleColor(color: SubtitleColor) {
        viewModelScope.launch { repo.setSubtitleColor(color) }
    }

    fun setCacheMb(mb: Int) {
        viewModelScope.launch {
            repo.setTorrServerCacheMb(mb)
            val s = repo.current()
            tsManager.applySettings(mb, s.torrServerConnectionsLimit)
        }
    }

    fun setConnectionsLimit(limit: Int) {
        viewModelScope.launch {
            repo.setTorrServerConnectionsLimit(limit)
            val s = repo.current()
            tsManager.applySettings(s.torrServerCacheMb, limit)
        }
    }

    fun setJacRedUrl(url: String) {
        viewModelScope.launch { repo.setJacRedUrl(url) }
    }

    fun setTmdbProxyUrl(url: String) {
        viewModelScope.launch { repo.setTmdbProxyUrl(url) }
    }

    fun setCatalogFilterMode(mode: CatalogFilterMode) {
        viewModelScope.launch { repo.setCatalogFilterMode(mode) }
    }

    fun setShowRatings(show: Boolean) {
        viewModelScope.launch { repo.setShowRatings(show) }
    }

    fun setShowDocumentaryTab(show: Boolean) {
        viewModelScope.launch { repo.setShowDocumentaryTab(show) }
    }

    fun setShowAnimationTab(show: Boolean) {
        viewModelScope.launch { repo.setShowAnimationTab(show) }
    }

    fun restartTorrServer() {
        tsManager.restartService()
    }

    fun checkForUpdates() {
        app.appUpdateManager.checkForUpdates(manual = true)
    }

    fun downloadAndInstallUpdate(release: UpdateReleaseInfo) {
        app.appUpdateManager.downloadAndInstall(release)
    }

    fun installReadyUpdate(apkFile: File) {
        app.appUpdateManager.triggerInstall(apkFile)
    }
}
