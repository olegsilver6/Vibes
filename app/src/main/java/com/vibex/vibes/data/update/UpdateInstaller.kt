package com.vibex.vibes.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.vibex.vibes.R
import java.io.File
import java.io.FileInputStream

sealed interface UpdateInstallOutcome {
    data object PendingUserAction : UpdateInstallOutcome
    data object Success : UpdateInstallOutcome
    data object Aborted : UpdateInstallOutcome
    data class Failure(val message: String) : UpdateInstallOutcome
}

object UpdateInstaller {
    const val ACTION_INSTALL_STATUS = "com.vibex.vibes.action.UPDATE_INSTALL_STATUS"
    private const val PREFS_NAME = "vibes_update_prefs"
    private const val KEY_PENDING_RELAUNCH_UNTIL_MS = "pending_relaunch_until_ms"
    internal const val RELAUNCH_WINDOW_MS = 5L * 60L * 1000L
    private const val APP_ICON_SIZE_PX = 192
    private const val COPY_BUFFER_BYTES = 64 * 1024

    fun mapInstallStatus(status: Int, statusMessage: String?): UpdateInstallOutcome =
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> UpdateInstallOutcome.PendingUserAction
            PackageInstaller.STATUS_SUCCESS -> UpdateInstallOutcome.Success
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateInstallOutcome.Aborted
            PackageInstaller.STATUS_FAILURE_STORAGE ->
                UpdateInstallOutcome.Failure("Недостаточно памяти для установки обновления")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                UpdateInstallOutcome.Failure("Конфликт подписи или установленного пакета")
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                UpdateInstallOutcome.Failure("Файл обновления несовместим с устройством")
            PackageInstaller.STATUS_FAILURE_INVALID ->
                UpdateInstallOutcome.Failure("Файл обновления повреждён")
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                UpdateInstallOutcome.Failure("Установка заблокирована системой")
            else -> {
                val detail = statusMessage?.trim()?.takeIf { it.isNotEmpty() }
                UpdateInstallOutcome.Failure(detail ?: "Не удалось установить обновление (код $status)")
            }
        }

    fun isPendingRelaunchValid(markedUntilMs: Long, nowMs: Long): Boolean =
        markedUntilMs > 0L && nowMs <= markedUntilMs && (markedUntilMs - nowMs) <= RELAUNCH_WINDOW_MS

    fun markPendingSelfUpdateRelaunch(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_PENDING_RELAUNCH_UNTIL_MS, nowMs + RELAUNCH_WINDOW_MS)
            .commit()
    }

    fun clearPendingSelfUpdateRelaunch(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_RELAUNCH_UNTIL_MS)
            .apply()
    }

    fun consumePendingSelfUpdateRelaunch(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val untilMs = prefs.getLong(KEY_PENDING_RELAUNCH_UNTIL_MS, 0L)
        if (untilMs != 0L) {
            prefs.edit().remove(KEY_PENDING_RELAUNCH_UNTIL_MS).commit()
        }
        return isPendingRelaunchValid(untilMs, nowMs)
    }

    fun cleanupUpdatesDir(context: Context) {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    /**
     * Installs an APK via [PackageInstaller.Session]. Must be called off the Main Thread.
     */
    fun installViaSession(context: Context, apkFile: File): Int {
        val packageInstaller = context.packageManager.packageInstaller
        runCatching {
            packageInstaller.mySessions.forEach { info ->
                runCatching { packageInstaller.abandonSession(info.sessionId) }
            }
        }

        val apkSize = apkFile.length()
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            setAppPackageName(context.packageName)
            setAppLabel(context.getString(R.string.app_name))
            if (apkSize > 0L) setSize(apkSize)
            loadAppIconBitmap(context)?.let { setAppIcon(it) }
        }

        val sessionId = packageInstaller.createSession(params)
        try {
            packageInstaller.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0L, apkSize).use { output ->
                    FileInputStream(apkFile).use { input ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                        }
                    }
                    session.fsync(output)
                }

                val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)

                markPendingSelfUpdateRelaunch(context)
                session.commit(pendingIntent.intentSender)
            }
            return sessionId
        } catch (err: Throwable) {
            clearPendingSelfUpdateRelaunch(context)
            runCatching { packageInstaller.abandonSession(sessionId) }
            throw err
        }
    }

    private fun loadAppIconBitmap(context: Context): Bitmap? = runCatching {
        val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher) ?: return@runCatching null
        drawable.toBitmap(APP_ICON_SIZE_PX, APP_ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
    }.getOrNull()
}
