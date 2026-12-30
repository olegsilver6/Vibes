package com.vibex.vibes.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vibex.vibes.torrserver.TorrServerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "vibes_settings")

enum class SubtitleSize(val label: String, val fraction: Float) {
    SMALL("Маленькие", 0.038f),
    NORMAL("Обычные", 0.045f),
    LARGE("Большие", 0.0533f),
    XLARGE("Огромные", 0.066f);

    companion object {
        fun fromName(name: String?): SubtitleSize = when (name?.uppercase()) {
            "XXSMALL", "XSMALL", "SMALL" -> SMALL
            "NORMAL" -> NORMAL
            "LARGE" -> LARGE
            "XLARGE" -> XLARGE
            else -> NORMAL
        }
    }
}

enum class SubtitleColor(val label: String, val argb: Long) {
    WHITE("Белый", 0xFFFFFFFF),
    YELLOW("Жёлтый", 0xFFFFDD33),
    GRAY("Светло-серый", 0xFFC8C8C8);

    companion object {
        fun fromName(name: String?): SubtitleColor =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WHITE
    }
}

enum class CatalogFilterMode(val label: String) {
    STRICT("Строгий"),
    ALL("Все релизы");

    companion object {
        fun fromName(name: String?): CatalogFilterMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STRICT
    }
}

enum class TorrServerMode(val label: String) {
    EMBEDDED("Встроенный"),
    EXTERNAL("Внешний");

    companion object {
        fun fromName(name: String?): TorrServerMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: EMBEDDED
    }
}

enum class TorrentSizePreset(
    val label: String,
    val maxMovieGb: Double,
    val maxBitrateMbps: Double
) {
    UNLIMITED("Максимум", Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY),
    BALANCED("Оптимальный (до 25 ГБ)", 25.0, 26.0),
    COMPACT("Компактный (до 10 ГБ)", 10.0, 12.0);

    companion object {
        fun fromName(name: String?): TorrentSizePreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: UNLIMITED
    }
}

enum class AudioPreference(val label: String) {
    RUSSIAN("Русская / Дубляж"),
    ORIGINAL("Оригинал");

    companion object {
        fun fromName(name: String?): AudioPreference =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: RUSSIAN
    }
}

data class AppSettings(
    val maxQuality: Int = 2160,
    val hdrEnabled: Boolean = true,
    val subtitleSize: SubtitleSize = SubtitleSize.NORMAL,
    val subtitleColor: SubtitleColor = SubtitleColor.WHITE,
    val torrServerCacheMb: Int = 96,
    val torrServerConnectionsLimit: Int = 25,
    val torrServerMode: TorrServerMode = TorrServerMode.EMBEDDED,
    val torrServerExternalUrl: String = "",
    val torrServerExternalUser: String = "",
    val torrServerExternalPass: String = "",
    val torrentSizePreset: TorrentSizePreset = TorrentSizePreset.UNLIMITED,
    val audioPreference: AudioPreference = AudioPreference.RUSSIAN,
    val jacRedUrl: String = DEFAULT_JACRED_URL,
    val tmdbProxyUrl: String = "",
    val catalogFilterMode: CatalogFilterMode = CatalogFilterMode.STRICT,
    val showRatings: Boolean = true,
    val showDocumentaryTab: Boolean = false,
    val showAnimationTab: Boolean = false
) {
    companion object {
        const val DEFAULT_JACRED_URL = "http://ns3bg91xvuqfvq9h.cfhttp.top"
        const val TORRSERVER_PORT = 9085
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MAX_QUALITY = intPreferencesKey("max_quality")
        val HDR_ENABLED = booleanPreferencesKey("hdr_enabled")
        val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        val SUBTITLE_COLOR = stringPreferencesKey("subtitle_color")
        val TS_CACHE_MB = intPreferencesKey("ts_cache_mb")
        val TS_CONNECTIONS_LIMIT = intPreferencesKey("ts_connections_limit")
        val TS_MODE = stringPreferencesKey("ts_mode")
        val TS_EXTERNAL_URL = stringPreferencesKey("ts_external_url")
        val TS_EXTERNAL_USER = stringPreferencesKey("ts_external_user")
        val TS_EXTERNAL_PASS = stringPreferencesKey("ts_external_pass")
        val TORRENT_SIZE_PRESET = stringPreferencesKey("torrent_size_preset")
        val AUDIO_PREFERENCE = stringPreferencesKey("audio_preference")
        val JACRED_URL = stringPreferencesKey("jacred_url")
        val TMDB_PROXY_URL = stringPreferencesKey("tmdb_proxy_url")
        val CATALOG_FILTER_MODE = stringPreferencesKey("catalog_filter_mode")
        val SHOW_RATINGS = booleanPreferencesKey("show_ratings")
        val SHOW_DOCUMENTARY_TAB = booleanPreferencesKey("show_documentary_tab")
        val SHOW_ANIMATION_TAB = booleanPreferencesKey("show_animation_tab")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }

    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow<AppSettings?>(null)
    private val rawSettingsFlow: Flow<AppSettings> = context.dataStore.data
        .map(::mapPreferences)
        .distinctUntilChanged()

    val settings: Flow<AppSettings> = _settings.filterNotNull()

    init {
        cacheScope.launch {
            rawSettingsFlow.collect { _settings.value = it }
        }
    }

    suspend fun current(): AppSettings =
        _settings.value ?: rawSettingsFlow.first().also { _settings.compareAndSet(null, it) }

    private suspend fun editSettings(block: (MutablePreferences) -> Unit) {
        val updated = context.dataStore.edit(block)
        _settings.value = mapPreferences(updated)
    }

    suspend fun setMaxQuality(quality: Int) = editSettings {
        it[Keys.MAX_QUALITY] = quality
    }

    suspend fun setHdrEnabled(enabled: Boolean) = editSettings {
        it[Keys.HDR_ENABLED] = enabled
    }

    suspend fun setSubtitleSize(size: SubtitleSize) = editSettings {
        it[Keys.SUBTITLE_SIZE] = size.name
    }

    suspend fun setSubtitleColor(color: SubtitleColor) = editSettings {
        it[Keys.SUBTITLE_COLOR] = color.name
    }

    suspend fun setTorrServerCacheMb(mb: Int) = editSettings {
        it[Keys.TS_CACHE_MB] = mb
    }

    suspend fun setTorrServerConnectionsLimit(limit: Int) = editSettings {
        it[Keys.TS_CONNECTIONS_LIMIT] = limit
    }

    suspend fun setTorrServerMode(mode: TorrServerMode) = editSettings {
        it[Keys.TS_MODE] = mode.name
    }

    suspend fun setTorrServerExternalConfig(url: String, user: String, pass: String) {
        val normalizedUrl = TorrServerClient.normalizeBaseUrl(url)
        val trimmedUser = user.trim()
        editSettings {
            it[Keys.TS_EXTERNAL_URL] = normalizedUrl
            it[Keys.TS_EXTERNAL_USER] = trimmedUser
            it[Keys.TS_EXTERNAL_PASS] = pass
        }
    }

    suspend fun setTorrentSizePreset(preset: TorrentSizePreset) = editSettings {
        it[Keys.TORRENT_SIZE_PRESET] = preset.name
    }

    suspend fun setAudioPreference(pref: AudioPreference) = editSettings {
        it[Keys.AUDIO_PREFERENCE] = pref.name
    }

    suspend fun setJacRedUrl(url: String) {
        val cleaned = url.trim().trimEnd('/').ifEmpty { AppSettings.DEFAULT_JACRED_URL }
        editSettings { it[Keys.JACRED_URL] = cleaned }
    }

    suspend fun setTmdbProxyUrl(url: String) {
        val cleaned = url.trim().trimEnd('/')
        editSettings { it[Keys.TMDB_PROXY_URL] = cleaned }
    }

    suspend fun setCatalogFilterMode(mode: CatalogFilterMode) = editSettings {
        it[Keys.CATALOG_FILTER_MODE] = mode.name
    }

    suspend fun setShowRatings(show: Boolean) = editSettings {
        it[Keys.SHOW_RATINGS] = show
    }

    suspend fun setShowDocumentaryTab(show: Boolean) = editSettings {
        it[Keys.SHOW_DOCUMENTARY_TAB] = show
    }

    suspend fun setShowAnimationTab(show: Boolean) = editSettings {
        it[Keys.SHOW_ANIMATION_TAB] = show
    }

    suspend fun lastUpdateCheckMs(): Long =
        context.dataStore.data.first()[Keys.LAST_UPDATE_CHECK_MS] ?: 0L

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    companion object {
        internal fun mapPreferences(prefs: Preferences): AppSettings = AppSettings(
            maxQuality = prefs[Keys.MAX_QUALITY] ?: 2160,
            hdrEnabled = prefs[Keys.HDR_ENABLED] ?: true,
            subtitleSize = SubtitleSize.fromName(prefs[Keys.SUBTITLE_SIZE]),
            subtitleColor = SubtitleColor.fromName(prefs[Keys.SUBTITLE_COLOR]),
            torrServerCacheMb = prefs[Keys.TS_CACHE_MB] ?: 96,
            torrServerConnectionsLimit = prefs[Keys.TS_CONNECTIONS_LIMIT] ?: 25,
            torrServerMode = TorrServerMode.fromName(prefs[Keys.TS_MODE]),
            torrServerExternalUrl = TorrServerClient.normalizeBaseUrl(prefs[Keys.TS_EXTERNAL_URL].orEmpty()),
            torrServerExternalUser = prefs[Keys.TS_EXTERNAL_USER]?.trim().orEmpty(),
            torrServerExternalPass = prefs[Keys.TS_EXTERNAL_PASS].orEmpty(),
            torrentSizePreset = TorrentSizePreset.fromName(prefs[Keys.TORRENT_SIZE_PRESET]),
            audioPreference = AudioPreference.fromName(prefs[Keys.AUDIO_PREFERENCE]),
            jacRedUrl = prefs[Keys.JACRED_URL]?.trim()?.trimEnd('/')
                ?.takeIf { it.isNotEmpty() } ?: AppSettings.DEFAULT_JACRED_URL,
            tmdbProxyUrl = prefs[Keys.TMDB_PROXY_URL]?.trim()?.trimEnd('/') ?: "",
            catalogFilterMode = CatalogFilterMode.fromName(prefs[Keys.CATALOG_FILTER_MODE]),
            showRatings = prefs[Keys.SHOW_RATINGS] ?: true,
            showDocumentaryTab = prefs[Keys.SHOW_DOCUMENTARY_TAB] ?: false,
            showAnimationTab = prefs[Keys.SHOW_ANIMATION_TAB] ?: false
        )
    }
}
