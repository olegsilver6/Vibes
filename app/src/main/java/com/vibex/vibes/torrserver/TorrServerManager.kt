package com.vibex.vibes.torrserver

import android.content.Context
import android.content.Intent
import android.os.Build
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.SettingsRepository
import com.vibex.vibes.data.settings.TorrServerMode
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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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
    private val logLock = Any()
    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)

    private val isPlaying = AtomicBoolean(false)
    private val embeddedServiceStarted = AtomicBoolean(false)
    private var backgroundStopJob: Job? = null

    @Volatile
    private var currentMode: TorrServerMode = TorrServerMode.EMBEDDED

    fun isExternalMode(): Boolean = currentMode == TorrServerMode.EXTERNAL

    private fun formatConnectionError(err: Throwable): String = when (err) {
        is UnknownHostException -> "Сервер не найден"
        is ConnectException -> "Не удалось подключиться к серверу"
        is SocketTimeoutException -> "Таймаут подключения"
        else -> err.message?.takeIf { it.isNotBlank() } ?: "Ошибка подключения"
    }

    suspend fun syncWithSettings() {
        val s = settingsRepository.current()
        val prevMode = currentMode
        currentMode = s.torrServerMode
        if (s.torrServerMode == TorrServerMode.EXTERNAL) {
            client.configureExternal(
                s.torrServerExternalUrl,
                s.torrServerExternalUser,
                s.torrServerExternalPass
            )
            if (embeddedServiceStarted.get() ||
                (prevMode == TorrServerMode.EMBEDDED && _state.value is TorrServerState.Running)
            ) {
                stopService()
            }
            testExternalConnection()
        } else {
            client.configureEmbedded()
            if (prevMode == TorrServerMode.EXTERNAL || _state.value is TorrServerState.Error) {
                _state.value = TorrServerState.Stopped
            }
            startService()
        }
    }

    suspend fun testExternalConnection(): Boolean {
        val s = settingsRepository.current()
        currentMode = TorrServerMode.EXTERNAL
        client.configureExternal(
            s.torrServerExternalUrl,
            s.torrServerExternalUser,
            s.torrServerExternalPass
        )
        if (client.currentBaseUrl().isBlank()) {
            _state.value = TorrServerState.Error("Укажите адрес внешнего TorrServer")
            return false
        }
        _state.value = TorrServerState.Starting
        val result = client.echoDetailed()
        return result.fold(
            onSuccess = { version ->
                _state.value = TorrServerState.Running(version)
                true
            },
            onFailure = { err ->
                _state.value = TorrServerState.Error(formatConnectionError(err))
                false
            }
        )
    }

    fun updateState(newState: TorrServerState) {
        _state.value = newState
    }

    fun appendLog(line: String) {
        synchronized(logLock) {
            if (logBuffer.size >= MAX_LOG_LINES) {
                logBuffer.removeFirst()
            }
            logBuffer.addLast(line)
            if (_logs.subscriptionCount.value > 0) {
                _logs.value = logBuffer.toList()
            }
        }
    }

    fun setPlayingActive(active: Boolean) {
        isPlaying.set(active)
        if (active) {
            backgroundStopJob?.cancel()
            backgroundStopJob = null
        }
    }

    fun startService() {
        if (currentMode == TorrServerMode.EXTERNAL) return
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        if (_state.value is TorrServerState.Running || _state.value is TorrServerState.Starting) return

        val intent = Intent(context, TorrServerService::class.java).apply {
            action = TorrServerService.ACTION_START
        }
        embeddedServiceStarted.set(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopService() {
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        embeddedServiceStarted.set(false)
        val intent = Intent(context, TorrServerService::class.java).apply {
            action = TorrServerService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }

    fun restartService() {
        scope.launch {
            if (currentMode == TorrServerMode.EXTERNAL) {
                testExternalConnection()
            } else {
                stopService()
                delay(800)
                startService()
            }
        }
    }

    fun dropTorrentAsync(hash: String) {
        if (hash.isBlank()) return
        scope.launch {
            runCatching { client.dropTorrent(hash) }
        }
    }

    fun onAppBackgrounded() {
        if (currentMode == TorrServerMode.EXTERNAL) return
        if (isPlaying.get()) return
        backgroundStopJob?.cancel()
        backgroundStopJob = scope.launch {
            delay(60_000)
            if (!isPlaying.get() && currentMode == TorrServerMode.EMBEDDED) {
                stopService()
            }
        }
    }

    fun onAppForegrounded() {
        backgroundStopJob?.cancel()
        backgroundStopJob = null
        scope.launch {
            syncWithSettings()
        }
    }

    suspend fun ensureReady(timeoutMs: Long = 12_000L): Boolean {
        val s = settingsRepository.current()
        currentMode = s.torrServerMode
        if (s.torrServerMode == TorrServerMode.EXTERNAL) {
            client.configureExternal(
                s.torrServerExternalUrl,
                s.torrServerExternalUser,
                s.torrServerExternalPass
            )
            return testExternalConnection()
        }
        client.configureEmbedded()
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
        if (currentMode == TorrServerMode.EMBEDDED && _state.value is TorrServerState.Running) {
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

    companion object {
        private const val MAX_LOG_LINES = 120
    }
}
