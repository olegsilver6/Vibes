package com.vibex.vibes.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.vibex.vibes.BuildConfig
import com.vibex.vibes.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

data class UpdateReleaseInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(
        val currentVersion: String,
        val releaseTitle: String = "",
        val notes: String = ""
    ) : UpdateState
    data class Available(val release: UpdateReleaseInfo) : UpdateState
    data class Downloading(
        val release: UpdateReleaseInfo,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateState
    data class ReadyToInstall(val release: UpdateReleaseInfo, val apkFile: File) : UpdateState
    data class Installing(val release: UpdateReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

class AppUpdateManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    baseHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = baseHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _bannerRelease = MutableStateFlow<UpdateReleaseInfo?>(null)
    val bannerRelease: StateFlow<UpdateReleaseInfo?> = _bannerRelease.asStateFlow()

    private val bannerFocused = MutableStateFlow(false)
    private val pendingInstallAfterPermission = AtomicBoolean(false)
    @Volatile private var bannerJob: Job? = null
    @Volatile private var checkJob: Job? = null
    @Volatile private var downloadJob: Job? = null
    private val installInProgress = AtomicBoolean(false)
    @Volatile private var lastPreparedRelease: UpdateReleaseInfo? = null
    @Volatile private var lastPreparedApkFile: File? = null
    private val dailyScheduled = AtomicBoolean(false)

    fun setBannerFocused(focused: Boolean) {
        bannerFocused.value = focused
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        bannerJob = null
        bannerFocused.value = false
        _bannerRelease.value = null
    }

    fun scheduleDailyCheck() {
        if (!dailyScheduled.compareAndSet(false, true)) return
        scope.launch {
            delay(STARTUP_CHECK_DELAY_MS)
            if (_state.value is UpdateState.Idle) {
                UpdateInstaller.cleanupUpdatesDir(context)
            }
            val lastCheck = runCatching { settingsRepository.lastUpdateCheckMs() }.getOrDefault(0L)
            val elapsed = System.currentTimeMillis() - lastCheck
            if (elapsed >= CHECK_INTERVAL_MS || elapsed < 0L) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading || current is UpdateState.Installing) return
        checkJob?.cancel()
        checkJob = scope.launch {
            if (manual) {
                _state.value = UpdateState.Checking
            }
            try {
                val release = fetchLatestRelease()
                runCatching { settingsRepository.setLastUpdateCheckMs(System.currentTimeMillis()) }

                if (release == null) {
                    if (manual) _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME)
                    return@launch
                }

                val rawVersion = release.tagName.ifBlank { release.name }
                val cleanVersion = normalizeVersion(rawVersion)
                val apkAsset = selectApkAsset(release.assets)
                if (isNewerVersion(rawVersion, BuildConfig.VERSION_NAME) && apkAsset != null) {
                    val info = UpdateReleaseInfo(
                        version = cleanVersion,
                        tagName = release.tagName.ifBlank { cleanVersion },
                        title = release.name.ifBlank { "Vibes v$cleanVersion" },
                        notes = release.body.trim(),
                        apkUrl = apkAsset.browserDownloadUrl,
                        apkName = apkAsset.name,
                        apkSizeBytes = apkAsset.size,
                        htmlUrl = release.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                    )
                    _state.value = UpdateState.Available(info)
                    if (!manual) {
                        showBanner(info)
                    }
                } else {
                    if (manual) {
                        _state.value = UpdateState.UpToDate(
                            currentVersion = BuildConfig.VERSION_NAME,
                            releaseTitle = release.name.ifBlank { "Vibes v$cleanVersion" },
                            notes = release.body.trim()
                        )
                    }
                }
            } catch (err: Throwable) {
                Log.w(TAG, "Update check failed: ${err::class.java.simpleName}: ${err.message}")
                if (manual) {
                    _state.value = UpdateState.Error(
                        err.message?.takeIf { it.isNotBlank() } ?: "Нет связи с GitHub"
                    )
                }
            }
        }
    }

    private fun showBanner(info: UpdateReleaseInfo) {
        bannerJob?.cancel()
        _bannerRelease.value = info
        bannerJob = scope.launch {
            delay(BANNER_AUTO_HIDE_MS)
            if (bannerFocused.value) {
                bannerFocused.first { !it }
                delay(BANNER_AFTER_BLUR_HIDE_MS)
            }
            _bannerRelease.value = null
        }
    }

    private fun fetchLatestRelease(): GitHubRelease? {
        val latestReq = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Vibes/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(latestReq).execute().use { resp ->
            when {
                resp.isSuccessful -> {
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return null
                    return json.decodeFromString<GitHubRelease>(body)
                }
                resp.code == 404 -> {
                    return fetchFallbackReleaseList()
                }
                else -> {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
            }
        }
    }

    private fun fetchFallbackReleaseList(): GitHubRelease? {
        val listReq = Request.Builder()
            .url(RELEASES_LIST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Vibes/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(listReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val releases = json.decodeFromString<List<GitHubRelease>>(body)
            return releases.firstOrNull { !it.draft && selectApkAsset(it.assets) != null }
                ?: releases.firstOrNull { !it.draft }
        }
    }

    fun downloadAndInstall(release: UpdateReleaseInfo) {
        val current = _state.value
        if (current is UpdateState.Downloading || current is UpdateState.Installing) return
        dismissBanner()
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
            val tmpFile = File(updatesDir, "Vibes_update.apk.tmp")
            val apkFile = File(updatesDir, "Vibes_update.apk")

            try {
                _state.value = UpdateState.Downloading(
                    release = release,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes
                )

                val req = Request.Builder()
                    .url(release.apkUrl)
                    .header("User-Agent", "Vibes/${BuildConfig.VERSION_NAME}")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Ошибка загрузки (HTTP ${resp.code})")
                    val body = resp.body ?: throw IllegalStateException("Пустой ответ сервера")
                    val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                    var downloaded = 0L
                    var lastEmitMs = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buf = ByteArray(DOWNLOAD_BUFFER_BYTES)
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmitMs = now
                                    val pct = if (total > 0L) {
                                        ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                                    } else 0
                                    _state.value = UpdateState.Downloading(
                                        release = release,
                                        progressPercent = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = total
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (!tmpFile.renameTo(apkFile)) {
                    tmpFile.copyTo(apkFile, overwrite = true)
                    tmpFile.delete()
                }

                lastPreparedRelease = release
                lastPreparedApkFile = apkFile
                _state.value = UpdateState.ReadyToInstall(release, apkFile)
                triggerInstall(apkFile)
            } catch (err: Throwable) {
                runCatching { tmpFile.delete() }
                Log.w(TAG, "Update download failed: ${err::class.java.simpleName}: ${err.message}")
                _state.value = UpdateState.Error(
                    err.message?.takeIf { it.isNotBlank() } ?: "Не удалось скачать файл обновления"
                )
            }
        }
    }

    fun triggerInstall(apkFile: File) {
        scope.launch {
            if (!apkFile.exists()) {
                _state.value = UpdateState.Error("Файл обновления не найден")
                return@launch
            }
            val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
            if (!canInstall) {
                val openedSettings = runCatching {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    pendingInstallAfterPermission.set(true)
                    context.startActivity(settingsIntent)
                }.isSuccess
                if (openedSettings) return@launch
                pendingInstallAfterPermission.set(false)
            }

            startSessionInstall(apkFile)
        }
    }

    fun onActivityResumed() {
        if (!pendingInstallAfterPermission.compareAndSet(true, false)) return
        val ready = _state.value as? UpdateState.ReadyToInstall ?: return
        scope.launch {
            val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            if (canInstall && ready.apkFile.exists()) {
                startSessionInstall(ready.apkFile)
            }
        }
    }

    private fun resolveRelease(state: UpdateState): UpdateReleaseInfo? = when (state) {
        is UpdateState.ReadyToInstall -> state.release
        is UpdateState.Installing -> state.release
        else -> lastPreparedRelease
    }

    private fun resolveApkFile(state: UpdateState): File? = when (state) {
        is UpdateState.ReadyToInstall -> state.apkFile
        is UpdateState.Installing -> state.apkFile
        else -> lastPreparedApkFile
    }

    private fun fallbackToLegacyInstaller(
        release: UpdateReleaseInfo?,
        apkFile: File?,
        failureMessage: String
    ) {
        val fallbackStarted = apkFile != null && apkFile.exists() && launchLegacyFileProviderInstaller(apkFile)
        if (fallbackStarted) {
            if (release != null) {
                _state.value = UpdateState.ReadyToInstall(release, apkFile)
            }
        } else {
            _state.value = UpdateState.Error(failureMessage)
        }
    }

    private fun startSessionInstall(apkFile: File) {
        if (!installInProgress.compareAndSet(false, true)) return
        val release = resolveRelease(_state.value)
        lastPreparedApkFile = apkFile
        if (release != null) {
            lastPreparedRelease = release
            _state.value = UpdateState.Installing(release, apkFile)
        }
        try {
            UpdateInstaller.installViaSession(context, apkFile)
        } catch (err: Throwable) {
            Log.w(TAG, "PackageInstaller session failed, falling back to ACTION_VIEW: ${err::class.java.simpleName}: ${err.message}")
            fallbackToLegacyInstaller(release, apkFile, "Не удалось открыть установщик пакетов")
        } finally {
            installInProgress.set(false)
        }
    }

    fun onInstallSessionResult(status: Int, statusMessage: String?, confirmIntent: Intent?) {
        val current = _state.value
        val release = resolveRelease(current)
        val apkFile = resolveApkFile(current)

        when (val outcome = UpdateInstaller.mapInstallStatus(status, statusMessage)) {
            UpdateInstallOutcome.PendingUserAction -> {
                if (confirmIntent == null) {
                    scope.launch {
                        UpdateInstaller.clearPendingSelfUpdateRelaunch(context)
                        _state.value = UpdateState.Error("Не удалось открыть окно подтверждения установки")
                    }
                    return
                }
                val started = runCatching {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirmIntent)
                }.onFailure { err ->
                    Log.w(TAG, "Failed starting confirmIntent: ${err::class.java.simpleName}: ${err.message}")
                }.isSuccess

                if (!started) {
                    scope.launch {
                        UpdateInstaller.clearPendingSelfUpdateRelaunch(context)
                        fallbackToLegacyInstaller(release, apkFile, "Не удалось открыть окно подтверждения установки")
                    }
                }
            }
            UpdateInstallOutcome.Success -> {
                scope.launch { UpdateInstaller.cleanupUpdatesDir(context) }
            }
            UpdateInstallOutcome.Aborted -> {
                scope.launch {
                    UpdateInstaller.clearPendingSelfUpdateRelaunch(context)
                    _state.value = if (release != null && apkFile != null && apkFile.exists()) {
                        UpdateState.ReadyToInstall(release, apkFile)
                    } else {
                        UpdateState.Idle
                    }
                }
            }
            is UpdateInstallOutcome.Failure -> {
                Log.w(TAG, "Update install failed (status=$status): ${outcome.message}")
                _state.value = UpdateState.Error(outcome.message)
                scope.launch { UpdateInstaller.clearPendingSelfUpdateRelaunch(context) }
            }
        }
    }

    private fun launchLegacyFileProviderInstaller(apkFile: File): Boolean =
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            Log.w(TAG, "Failed launching package installer: ${err::class.java.simpleName}: ${err.message}")
        }.isSuccess

    companion object {
        private const val TAG = "VibesUpdater"
        const val REPO_OWNER = "olegsilver6"
        const val REPO_NAME = "Vibes"
        const val RELEASES_PAGE_URL = "https://github.com/olegsilver6/Vibes/releases"
        private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
        private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=5"
        const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val STARTUP_CHECK_DELAY_MS = 4_000L
        private const val BANNER_AUTO_HIDE_MS = 10_000L
        private const val BANNER_AFTER_BLUR_HIDE_MS = 2_500L
        private const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 150L

        fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V")

        fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
            val remote = normalizeVersion(remoteVersion)
            val current = normalizeVersion(currentVersion)
            val remoteParts = parseNumericParts(remote) ?: return false
            val currentParts = parseNumericParts(current) ?: return false

            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }

            val remotePre = remote.contains('-')
            val currentPre = current.contains('-')
            return currentPre && !remotePre
        }

        private fun parseNumericParts(version: String): List<Int>? {
            val core = version.substringBefore('-').substringBefore('+').trim()
            if (core.isEmpty()) return null
            val segments = core.split('.')
            val result = ArrayList<Int>(segments.size)
            for (seg in segments) {
                val num = seg.toIntOrNull() ?: return null
                if (num < 0) return null
                result.add(num)
            }
            return result
        }

        fun selectApkAsset(assets: List<GitHubAsset>): GitHubAsset? {
            val apks = assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }
            return apks.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
                ?: apks.firstOrNull()
        }
    }
}
