package com.vibex.vibes.data.jacred

import android.util.Log
import com.vibex.vibes.data.net.SingleFlight
import com.vibex.vibes.data.net.TtlLruCache
import com.vibex.vibes.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class JacRedClient(
    private val baseUrlProvider: suspend () -> String,
    client: OkHttpClient = OkHttpClient.Builder().build(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    },
    clockMs: () -> Long = System::currentTimeMillis
) {
    constructor(
        settingsRepository: SettingsRepository,
        client: OkHttpClient = OkHttpClient.Builder().build(),
        json: Json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    ) : this(
        baseUrlProvider = { settingsRepository.current().jacRedUrl },
        client = client,
        json = json
    )

    private val httpClient: OkHttpClient = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val searchCache = TtlLruCache<String, List<JacRedResult>>(24, 4L * 60_000L, clockMs)
    private val searchFlight = SingleFlight<String, List<JacRedResult>>()

    suspend fun search(
        title: String,
        originalTitle: String,
        year: Int,
        isSerial: Boolean,
        forceRefresh: Boolean = false
    ): List<JacRedResult> {
        val baseUrl = baseUrlProvider()
        val cacheKey = "$baseUrl|${title.trim().lowercase()}|${originalTitle.trim().lowercase()}|$year|$isSerial"
        if (!forceRefresh) {
            searchCache.get(cacheKey)?.let { return it }
            return searchFlight.execute(cacheKey) {
                searchCache.get(cacheKey)?.let { return@execute it }
                val found = performSearch(baseUrl, title, originalTitle, year, isSerial)
                if (found.isNotEmpty()) {
                    searchCache.put(cacheKey, found)
                }
                found
            }
        }
        val found = performSearch(baseUrl, title, originalTitle, year, isSerial)
        if (found.isNotEmpty()) {
            searchCache.put(cacheKey, found)
        }
        return found
    }

    private suspend fun performSearch(
        baseUrl: String,
        title: String,
        originalTitle: String,
        year: Int,
        isSerial: Boolean
    ): List<JacRedResult> {
        val isSerialParam = isSerialCode(isSerial)
        val primaryQuery = originalTitle.ifBlank { title }.trim()

        // 1. Primary: original title + metadata + year + exact is_serial (1=movie, 2=series)
        val first = fetch(
            baseUrl = baseUrl,
            query = primaryQuery,
            title = title,
            titleOriginal = originalTitle,
            year = year,
            isSerialParam = isSerialParam
        )
        if (first.isNotEmpty()) return first

        // 2. Fallback: Russian title without year (helps multi-year series & Russian tracker titles)
        if (title.isNotBlank()) {
            val second = fetch(
                baseUrl = baseUrl,
                query = title.trim(),
                title = title,
                titleOriginal = originalTitle,
                year = 0,
                isSerialParam = isSerialParam
            )
            if (second.isNotEmpty()) return second
        }

        // 3. Fallback: bare query without year or is_serial filter
        val bareQuery = title.ifBlank { originalTitle }.trim()
        if (bareQuery.isNotBlank()) {
            return fetch(
                baseUrl = baseUrl,
                query = bareQuery,
                title = "",
                titleOriginal = "",
                year = 0,
                isSerialParam = 0
            )
        }
        return emptyList()
    }

    private suspend fun fetch(
        baseUrl: String,
        query: String,
        title: String,
        titleOriginal: String,
        year: Int,
        isSerialParam: Int
    ): List<JacRedResult> = withContext(Dispatchers.IO) {
        val url = buildSearchUrl(
            baseUrl = baseUrl,
            query = query,
            title = title,
            titleOriginal = titleOriginal,
            year = year,
            isSerialParam = isSerialParam
        )

        runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    runCatching { Log.w(TAG, "HTTP ${resp.code} for $url") }
                    return@use emptyList()
                }
                val raw = resp.body?.string() ?: return@use emptyList()
                val parsed = json.decodeFromString<JacRedResponse>(raw)
                val filtered = parsed.results.filter { item ->
                    isAllowedTracker(item.tracker) && !item.resolvedLink.isNullOrBlank()
                }
                runCatching { Log.d(TAG, "Query '$query' -> ${parsed.results.size} raw, ${filtered.size} filtered") }
                filtered
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "Search failed for '$query': ${err::class.java.simpleName}: ${err.message}") }
        }.getOrDefault(emptyList())
    }

    private fun isAllowedTracker(tracker: String): Boolean {
        if (tracker.isBlank()) return true
        val parts = tracker.split(',').map { it.trim().lowercase() }
        return parts.any { it in ALLOWED_TRACKERS }
    }

    companion object {
        private const val TAG = "JacRedClient"

        // JacRed WebAPI contract: 1 = movie, 2 = TV series
        internal fun isSerialCode(isSerial: Boolean): Int = if (isSerial) 2 else 1

        internal fun buildSearchUrl(
            baseUrl: String,
            query: String,
            title: String,
            titleOriginal: String,
            year: Int,
            isSerialParam: Int
        ): String = buildString {
            append(baseUrl.trimEnd('/'))
            append("/api/v2.0/indexers/all/results?query=")
            append(URLEncoder.encode(query, "UTF-8"))
            if (title.isNotBlank()) append("&title=").append(URLEncoder.encode(title, "UTF-8"))
            if (titleOriginal.isNotBlank()) append("&title_original=").append(URLEncoder.encode(titleOriginal, "UTF-8"))
            if (year > 0) append("&year=").append(year)
            if (isSerialParam > 0) append("&is_serial=").append(isSerialParam)
        }

        // Exact 15 trackers from VibeXFilms/lampac/current.conf
        val ALLOWED_TRACKERS = setOf(
            "rutracker",
            "rutor",
            "kinozal",
            "nnmclub",
            "megapeer",
            "bitru",
            "toloka",
            "lostfilm",
            "baibako",
            "torrentby",
            "hdrezka",
            "selezen",
            "animelayer",
            "anilibria",
            "anifilm"
        )
    }
}
