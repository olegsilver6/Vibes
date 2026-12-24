package com.vibex.vibes.data.skip

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class SkipSegmentType { RECAP, INTRO, OUTRO }

data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long
) {
    val label: String
        get() = when (type) {
            SkipSegmentType.RECAP -> "Пропустить повтор"
            SkipSegmentType.INTRO -> "Пропустить заставку"
            SkipSegmentType.OUTRO -> "Пропустить титры"
        }

    fun isActiveAt(positionMs: Long): Boolean =
        endMs > startMs + 3_000L && positionMs in startMs until (endMs - 1_500L)
}

/**
 * Fetches crowdsourced TV intro / recap / outro timestamps by IMDb ID from:
 * 1. IntroDB (https://api.introdb.app)
 * 2. SkipDB  (https://api.skipdb.tv)
 * 3. IntroHater (https://introhater.com)
 */
class SkipIntroClient(
    baseClient: OkHttpClient
) {
    private val client = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    private val cache = LruCache<String, List<SkipSegment>>(100)

    private data class FetchResult(val body: String?, val networkError: Boolean)

    suspend fun fetchSegments(
        imdbId: String?,
        season: Int,
        episode: Int,
        durationSec: Int = 0,
        tmdbId: Int = 0
    ): List<SkipSegment> = withContext(Dispatchers.IO) {
        val cleanImdb = imdbId?.trim()?.takeIf { it.startsWith("tt") }
        if (cleanImdb == null && tmdbId <= 0) return@withContext emptyList()
        if (season <= 0 || episode <= 0) return@withContext emptyList()

        val key = "${cleanImdb ?: "tmdb$tmdbId"}:$season:$episode"
        cache.get(key)?.let { return@withContext it }

        val collected = mutableListOf<SkipSegment>()
        var hadNetworkFailure = false

        // 1. Primary: IntroDB
        if (cleanImdb != null) {
            val res = fetchBody("https://api.introdb.app/segments?imdb_id=$cleanImdb&season=$season&episode=$episode")
            if (res.networkError) hadNetworkFailure = true
            res.body?.let { body ->
                val (segs, noIntro) = parseIntroDb(body)
                collected.addAll(segs)
                if (segs.any { it.type == SkipSegmentType.INTRO } || (noIntro && segs.isNotEmpty())) {
                    cache.put(key, collected)
                    runCatching { Log.i(TAG, "IntroDB hit for $key -> $collected") }
                    return@withContext collected
                }
            }
        }

        // 2. Fallback 1: SkipDB
        if (cleanImdb != null) {
            val durQuery = if (durationSec > 0) "&duration=$durationSec" else ""
            val res = fetchBody("https://api.skipdb.tv/api/segments?imdb_id=$cleanImdb&season=$season&episode=$episode$durQuery")
            if (res.networkError) hadNetworkFailure = true
            res.body?.let { body ->
                val segs = parseSkipDb(body)
                mergeMissing(collected, segs)
                if (collected.any { it.type == SkipSegmentType.INTRO }) {
                    cache.put(key, collected)
                    runCatching { Log.i(TAG, "SkipDB hit for $key -> $collected") }
                    return@withContext collected
                }
            }
        }

        // 3. Fallback 2: TheIntroDB v2 (supports tmdb_id)
        if (tmdbId > 0) {
            val res = fetchBody("https://api.theintrodb.org/v2/media?tmdb_id=$tmdbId&season=$season&episode=$episode")
            if (res.networkError) hadNetworkFailure = true
            res.body?.let { body ->
                val segs = parseTheIntroDb(body)
                mergeMissing(collected, segs)
                if (collected.any { it.type == SkipSegmentType.INTRO }) {
                    cache.put(key, collected)
                    runCatching { Log.i(TAG, "TheIntroDB hit for $key -> $collected") }
                    return@withContext collected
                }
            }
        }

        // 4. Fallback 3: IntroHater
        if (cleanImdb != null) {
            val res = fetchBody("https://introhater.com/api/v1/segments/$cleanImdb:$season:$episode")
            if (res.networkError) hadNetworkFailure = true
            res.body?.let { body ->
                val segs = parseIntroHater(body)
                mergeMissing(collected, segs)
                if (segs.isNotEmpty()) {
                    runCatching { Log.i(TAG, "IntroHater hit for $key -> $collected") }
                }
            }
        }

        if (collected.isNotEmpty() || !hadNetworkFailure) {
            cache.put(key, collected)
        }
        collected
    }

    private fun fetchBody(url: String): FetchResult = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use FetchResult(null, networkError = false)
            FetchResult(resp.body?.string(), networkError = false)
        }
    }.getOrElse { err ->
        runCatching { Log.w(TAG, "Request failed ($url): ${err::class.java.simpleName}: ${err.message}") }
        FetchResult(null, networkError = true)
    }

    private fun mergeMissing(target: MutableList<SkipSegment>, incoming: List<SkipSegment>) {
        val existingTypes = target.map { it.type }.toMutableSet()
        for (seg in incoming) {
            if (existingTypes.add(seg.type)) {
                target.add(seg)
            }
        }
    }

    companion object {
        private const val TAG = "SkipIntroClient"

        internal fun parseIntroDb(raw: String): Pair<List<SkipSegment>, Boolean> = runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            val noIntro = root["no_intro"]?.jsonPrimitive?.booleanOrNull == true
            val list = mutableListOf<SkipSegment>()
            parseSegmentObj(root["recap"] as? JsonObject, SkipSegmentType.RECAP)?.let(list::add)
            parseSegmentObj(root["intro"] as? JsonObject, SkipSegmentType.INTRO)?.let(list::add)
            parseSegmentObj(root["outro"] as? JsonObject, SkipSegmentType.OUTRO)?.let(list::add)
            list to noIntro
        }.getOrDefault(emptyList<SkipSegment>() to false)

        internal fun parseSkipDb(raw: String): List<SkipSegment> = runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            val segs = root["segments"] as? JsonObject ?: return@runCatching emptyList()
            val list = mutableListOf<SkipSegment>()
            parseSegmentObj(segs["recap"] as? JsonObject, SkipSegmentType.RECAP)?.let(list::add)
            parseSegmentObj(segs["intro"] as? JsonObject, SkipSegmentType.INTRO)?.let(list::add)
            parseSegmentObj(segs["outro"] as? JsonObject, SkipSegmentType.OUTRO)?.let(list::add)
            list
        }.getOrDefault(emptyList())

        internal fun parseTheIntroDb(raw: String): List<SkipSegment> = runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            val list = mutableListOf<SkipSegment>()
            fun parseFirstStartEnd(key: String, type: SkipSegmentType) {
                val arr = root[key]?.jsonArray ?: return
                val obj = arr.firstOrNull()?.jsonObject ?: return
                val startMs = (obj["start_ms"]?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L)
                val endMs = obj["end_ms"]?.jsonPrimitive?.longOrNull ?: return
                if (endMs > startMs + 3_000L) {
                    list.add(SkipSegment(type, startMs, endMs))
                }
            }
            parseFirstStartEnd("recap", SkipSegmentType.RECAP)
            parseFirstStartEnd("intro", SkipSegmentType.INTRO)
            root["credits"]?.jsonArray?.firstOrNull()?.jsonObject?.let { obj ->
                val startMs = obj["start_ms"]?.jsonPrimitive?.longOrNull ?: return@let
                if (startMs > 60_000L) {
                    val endMs = obj["end_ms"]?.jsonPrimitive?.longOrNull ?: Long.MAX_VALUE
                    if (endMs > startMs + 3_000L) {
                        list.add(SkipSegment(SkipSegmentType.OUTRO, startMs, endMs))
                    }
                }
            }
            list
        }.getOrDefault(emptyList())

        internal fun parseIntroHater(raw: String): List<SkipSegment> = runCatching {
            val arr = Json.parseToJsonElement(raw).jsonArray
            val list = mutableListOf<SkipSegment>()
            for (elem in arr) {
                val obj = elem.jsonObject
                val startSec = obj["start"]?.jsonPrimitive?.doubleOrNull ?: continue
                val endSec = obj["end"]?.jsonPrimitive?.doubleOrNull ?: continue
                val label = obj["label"]?.jsonPrimitive?.content?.lowercase().orEmpty()
                val type = when {
                    label.contains("recap") -> SkipSegmentType.RECAP
                    label.contains("outro") || label.contains("credit") -> SkipSegmentType.OUTRO
                    label.contains("intro") || label.contains("opening") -> SkipSegmentType.INTRO
                    else -> continue
                }
                val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val endMs = (endSec * 1000.0).toLong()
                if (endMs > startMs + 3_000L) {
                    list.add(SkipSegment(type, startMs, endMs))
                }
            }
            list
        }.getOrDefault(emptyList())

        private fun parseSegmentObj(obj: JsonObject?, type: SkipSegmentType): SkipSegment? {
            if (obj == null) return null
            val startMs = obj["start_ms"]?.jsonPrimitive?.longOrNull
                ?: obj["start_sec"]?.jsonPrimitive?.doubleOrNull?.times(1000.0)?.toLong()
                ?: return null
            val endMs = obj["end_ms"]?.jsonPrimitive?.longOrNull
                ?: obj["end_sec"]?.jsonPrimitive?.doubleOrNull?.times(1000.0)?.toLong()
                ?: return null
            if (startMs < 0L || endMs <= startMs + 3_000L) return null
            return SkipSegment(type, startMs, endMs)
        }
    }
}
