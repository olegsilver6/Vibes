package com.vibex.vibes.torrserver

import android.content.Context
import android.content.Intent
import android.os.Build
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class TorrServerManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    val client: TorrServerClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<TorrServerState>(TorrServerState.Stopped)
    val state: StateFlow<TorrServerState> = _state.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val isPlaying = AtomicBoolean(false)
    private var backgroundStopJob: Job? = null

    fun updateState(newState: TorrServerState) {
        _state.value = newState
    }

    fun appendLog(line: String) {
        val current = _logs.value
        _logs.value = (current + line).takeLast(120)
    }

    fun setPlayingActive(active: Boolean) {
        isPlaying.set(active)
        if (active) {
            backgroundStopJob?.cancel()
            backgroundStopJob = null
        }
    }

    fun startService() {
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        if (_state.value is TorrServerState.Running || _state.value is TorrServerState.Starting) return

        val intent = Intent(context, TorrServerService::class.java).apply {
            action = TorrServerService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopService() {
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        val intent = Intent(context, TorrServerService::class.java).apply {
            action = TorrServerService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }

    fun restartService() {
        scope.launch {
            stopService()
            delay(800)
            startService()
        }
    }

    fun onAppBackgrounded() {
        if (isPlaying.get()) return
        backgroundStopJob?.cancel()
        backgroundStopJob = scope.launch {
            delay(60_000)
            if (!isPlaying.get()) {
                stopService()
            }
        }
    }

    fun onAppForegrounded() {
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        startService()
    }

    suspend fun ensureReady(timeoutMs: Long = 12_000L): Boolean {
        if (_state.value is TorrServerState.Running) return true
        startService()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (_state.value) {
                is TorrServerState.Running -> return true
                is TorrServerState.Error -> return false
                else -> delay(250)
            }
        }
        return client.echo() != null
    }

    suspend fun applySettings(cacheMb: Int, connectionsLimit: Int) {
        writeSettingsFile(ensureDataDir(), cacheMb, connectionsLimit)
        if (_state.value is TorrServerState.Running) {
            client.updateSettings(cacheMb, connectionsLimit)
        }
    }

    fun ensureDataDir(): File {
        val dir = File(context.filesDir, "torrserver")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun writeSettingsFile(dataDir: File, cacheMb: Int, connectionsLimit: Int) {
        val cacheBytes = cacheMb.toLong() * 1024L * 1024L
        val settingsFile = File(dataDir, "settings.json")
        // Exact BitTorr tuning ported from VibeXFilms/lampac/data/ts/settings.json
        val json = """
            {
              "BitTorr": {
                "CacheSize": $cacheBytes,
                "ConnectionsLimit": $connectionsLimit,
                "DisableDHT": false,
                "DisablePEX": false,
                "DisableTCP": false,
                "DisableUPNP": false,
                "DisableUTP": false,
                "DisableUpload": false,
                "DownloadRateLimit": 0,
                "EnableDLNA": false,
                "EnableDebug": false,
                "EnableIPv6": false,
                "EnableRutorSearch": false,
                "ForceEncrypt": false,
                "FriendlyName": "Vibes TV",
                "PeersListenPort": 0,
                "PreloadCache": 0,
                "ReaderReadAHead": 83,
                "RemoveCacheOnDrop": false,
                "ResponsiveMode": false,
                "RetrackersMode": 1,
                "SslCert": "",
                "SslKey": "",
                "SslPort": 0,
                "TorrentDisconnectTimeout": 180,
                "TorrentsSavePath": "",
                "UploadRateLimit": 0,
                "UseDisk": false
              }
            }
        """.trimIndent()
        settingsFile.writeText(json)
    }

    suspend fun ensureDefaultSettingsFile(dataDir: File) {
        val s: AppSettings = settingsRepository.current()
        writeSettingsFile(dataDir, s.torrServerCacheMb, s.torrServerConnectionsLimit)
    }
}
