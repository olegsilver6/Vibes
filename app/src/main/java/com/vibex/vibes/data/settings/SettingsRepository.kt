package com.vibex.vibes.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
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

data class AppSettings(
    val maxQuality: Int = 2160,
    val hdrEnabled: Boolean = true,
    val subtitleSize: SubtitleSize = SubtitleSize.NORMAL,
    val subtitleColor: SubtitleColor = SubtitleColor.WHITE,
    val torrServerCacheMb: Int = 96,
    val torrServerConnectionsLimit: Int = 25,
    val jacRedUrl: String = DEFAULT_JACRED_URL,
    val tmdbProxyUrl: String = "",
    val catalogFilterMode: CatalogFilterMode = CatalogFilterMode.STRICT,
    val showRatings: Boolean = true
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
        val JACRED_URL = stringPreferencesKey("jacred_url")
        val TMDB_PROXY_URL = stringPreferencesKey("tmdb_proxy_url")
        val CATALOG_FILTER_MODE = stringPreferencesKey("catalog_filter_mode")
        val SHOW_RATINGS = booleanPreferencesKey("show_ratings")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }

    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedSettings: AppSettings? = null

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            maxQuality = prefs[Keys.MAX_QUALITY] ?: 2160,
            hdrEnabled = prefs[Keys.HDR_ENABLED] ?: true,
            subtitleSize = SubtitleSize.fromName(prefs[Keys.SUBTITLE_SIZE]),
            subtitleColor = SubtitleColor.fromName(prefs[Keys.SUBTITLE_COLOR]),
            torrServerCacheMb = prefs[Keys.TS_CACHE_MB] ?: 96,
            torrServerConnectionsLimit = prefs[Keys.TS_CONNECTIONS_LIMIT] ?: 25,
            jacRedUrl = prefs[Keys.JACRED_URL]?.trim()?.trimEnd('/')
                ?.takeIf { it.isNotEmpty() } ?: AppSettings.DEFAULT_JACRED_URL,
            tmdbProxyUrl = prefs[Keys.TMDB_PROXY_URL]?.trim()?.trimEnd('/') ?: "",
            catalogFilterMode = CatalogFilterMode.fromName(prefs[Keys.CATALOG_FILTER_MODE]),
            showRatings = prefs[Keys.SHOW_RATINGS] ?: true
        ).also { cachedSettings = it }
    }

    init {
        cacheScope.launch {
            settings.collect { cachedSettings = it }
        }
    }

    suspend fun current(): AppSettings = cachedSettings ?: settings.first().also { cachedSettings = it }

    suspend fun setMaxQuality(quality: Int) {
        cachedSettings = current().copy(maxQuality = quality)
        context.dataStore.edit { it[Keys.MAX_QUALITY] = quality }
    }

    suspend fun setHdrEnabled(enabled: Boolean) {
        cachedSettings = current().copy(hdrEnabled = enabled)
        context.dataStore.edit { it[Keys.HDR_ENABLED] = enabled }
    }

    suspend fun setSubtitleSize(size: SubtitleSize) {
        cachedSettings = current().copy(subtitleSize = size)
        context.dataStore.edit { it[Keys.SUBTITLE_SIZE] = size.name }
    }

    suspend fun setSubtitleColor(color: SubtitleColor) {
        cachedSettings = current().copy(subtitleColor = color)
        context.dataStore.edit { it[Keys.SUBTITLE_COLOR] = color.name }
    }

    suspend fun setTorrServerCacheMb(mb: Int) {
        cachedSettings = current().copy(torrServerCacheMb = mb)
        context.dataStore.edit { it[Keys.TS_CACHE_MB] = mb }
    }

    suspend fun setTorrServerConnectionsLimit(limit: Int) {
        cachedSettings = current().copy(torrServerConnectionsLimit = limit)
        context.dataStore.edit { it[Keys.TS_CONNECTIONS_LIMIT] = limit }
    }

    suspend fun setJacRedUrl(url: String) {
        val cleaned = url.trim().trimEnd('/').ifEmpty { AppSettings.DEFAULT_JACRED_URL }
        cachedSettings = current().copy(jacRedUrl = cleaned)
        context.dataStore.edit { it[Keys.JACRED_URL] = cleaned }
    }

    suspend fun setTmdbProxyUrl(url: String) {
        val cleaned = url.trim().trimEnd('/')
        cachedSettings = current().copy(tmdbProxyUrl = cleaned)
        context.dataStore.edit { it[Keys.TMDB_PROXY_URL] = cleaned }
    }

    suspend fun setCatalogFilterMode(mode: CatalogFilterMode) {
        cachedSettings = current().copy(catalogFilterMode = mode)
        context.dataStore.edit { it[Keys.CATALOG_FILTER_MODE] = mode.name }
    }

    suspend fun setShowRatings(show: Boolean) {
        cachedSettings = current().copy(showRatings = show)
        context.dataStore.edit { it[Keys.SHOW_RATINGS] = show }
    }

    suspend fun lastUpdateCheckMs(): Long =
        context.dataStore.data.first()[Keys.LAST_UPDATE_CHECK_MS] ?: 0L

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }
}
