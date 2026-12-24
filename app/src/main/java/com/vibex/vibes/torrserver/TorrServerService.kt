package com.vibex.vibes.torrserver

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.vibex.vibes.MainActivity
import com.vibex.vibes.R
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class TorrServerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var process: Process? = null
    private var startupJob: Job? = null

    private val manager: TorrServerManager
        get() = (application as VibesApp).torrServerManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTorrServer()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                promoteToForeground()
                startTorrServerIfNeeded()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startTorrServerIfNeeded() {
        if (process?.isAlive == true && manager.state.value is TorrServerState.Running) return
        if (startupJob?.isActive == true) return

        manager.updateState(TorrServerState.Starting)
        startupJob = scope.launch {
            try {
                val existingVersion = manager.client.echo()
                if (!existingVersion.isNullOrBlank()) {
                    manager.appendLog("TorrServer already running: $existingVersion")
                    manager.updateState(TorrServerState.Running(existingVersion))
                    return@launch
                }

                val binary = File(applicationInfo.nativeLibraryDir, "libtorrserver.so")
                if (!binary.exists()) {
                    val msg = "Не найден встроенный бинарник TorrServer: ${binary.absolutePath}"
                    manager.appendLog(msg)
                    manager.updateState(TorrServerState.Error(msg))
                    return@launch
                }
                if (!binary.canExecute()) {
                    binary.setExecutable(true, false)
                }

                val dataDir = manager.ensureDataDir()
                manager.ensureDefaultSettingsFile(dataDir)

                val pb = ProcessBuilder(
                    binary.absolutePath,
                    "-p", AppSettings.TORRSERVER_PORT.toString(),
                    "-d", dataDir.absolutePath
                ).apply {
                    directory(dataDir)
                    redirectErrorStream(true)
                }

                val proc = pb.start()
                process = proc

                launch(Dispatchers.IO) {
                    runCatching {
                        BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                            while (isActive) {
                                val line = reader.readLine() ?: break
                                manager.appendLog(line)
                            }
                        }
                    }
                }

                val deadline = System.currentTimeMillis() + 10_000L
                while (System.currentTimeMillis() < deadline && proc.isAlive) {
                    val version = manager.client.echo()
                    if (!version.isNullOrBlank()) {
                        manager.appendLog("TorrServer ready: $version")
                        manager.updateState(TorrServerState.Running(version))
                        return@launch
                    }
                    delay(250)
                }

                if (!proc.isAlive) {
                    val exitCode = runCatching { proc.exitValue() }.getOrDefault(-1)
                    manager.updateState(TorrServerState.Error("TorrServer завершился (код $exitCode)"))
                } else {
                    manager.updateState(TorrServerState.Error("Таймаут запуска TorrServer"))
                }
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                manager.appendLog("TorrServer error: $msg")
                manager.updateState(TorrServerState.Error(msg))
            }
        }
    }

    private fun stopTorrServer() {
        startupJob?.cancel()
        startupJob = null
        val proc = process
        process = null
        scope.launch {
            runCatching { manager.client.shutdown() }
            runCatching {
                proc?.let {
                    it.destroy()
                    delay(300)
                    if (it.isAlive) it.destroyForcibly()
                }
            }
            manager.updateState(TorrServerState.Stopped)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopTorrServer()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching {
            process?.destroy()
            process = null
        }
        manager.updateState(TorrServerState.Stopped)
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.torrserver_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.torrserver_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.torrserver_notif_title))
            .setContentText(getString(R.string.torrserver_notif_text))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val ACTION_START = "com.vibex.vibes.action.START_TORRSERVER"
        const val ACTION_STOP = "com.vibex.vibes.action.STOP_TORRSERVER"
        private const val CHANNEL_ID = "vibes_torrserver"
        private const val NOTIFICATION_ID = 9085
    }
}
