package com.vibex.vibes.torrserver

import android.util.Log
import com.vibex.vibes.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class TorrServerClient(
    private val port: Int = AppSettings.TORRSERVER_PORT,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    },
    baseHttpClient: OkHttpClient? = null
) {
    private data class EndpointConfig(
        val baseUrl: String,
        val authHeader: String?
    )

    @Volatile
    private var config = EndpointConfig("http://127.0.0.1:$port", null)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = (baseHttpClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            val auth = authHeaderForUrl(req.url.toString())
            if (auth != null && req.header("Authorization") == null) {
                chain.proceed(req.newBuilder().header("Authorization", auth).build())
            } else {
                chain.proceed(req)
            }
        }
        .build()

    val streamHttpClient: OkHttpClient = client.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val fastClient = client.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val preloadClient = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun configureEmbedded() {
        config = EndpointConfig("http://127.0.0.1:$port", null)
    }

    fun configureExternal(rawUrl: String, username: String = "", password: String = "") {
        val normalized = normalizeBaseUrl(rawUrl)
        val auth = if (username.isNotBlank() || password.isNotBlank()) {
            Credentials.basic(username, password, Charsets.UTF_8)
        } else {
            null
        }
        config = EndpointConfig(normalized, auth)
    }

    fun currentBaseUrl(): String = config.baseUrl

    fun authHeaderForUrl(url: String): String? {
        val cfg = config
        val auth = cfg.authHeader ?: return null
        val baseParsed = cfg.baseUrl.toHttpUrlOrNull() ?: return null
        val targetParsed = url.toHttpUrlOrNull() ?: return null
        return if (
            baseParsed.scheme.equals(targetParsed.scheme, ignoreCase = true) &&
            baseParsed.host.equals(targetParsed.host, ignoreCase = true) &&
            baseParsed.port == targetParsed.port
        ) {
            auth
        } else {
            null
        }
    }

    suspend fun echoDetailed(): Result<String> = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Не указан адрес TorrServer"))
        }
        runCatching {
            val req = Request.Builder().url("$base/echo").get().build()
            fastClient.newCall(req).execute().use { resp ->
                when {
                    resp.code == 401 || resp.code == 403 ->
                        error("Ошибка авторизации (HTTP ${resp.code}): проверьте логин и пароль")
                    !resp.isSuccessful ->
                        error("Сервер ответил HTTP ${resp.code}")
                    else ->
                        resp.body?.string()?.trim()?.ifEmpty { "OK" } ?: "OK"
                }
            }
        }
    }

    suspend fun echo(): String? = echoDetailed().getOrNull()

    suspend fun shutdown(): Boolean = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank()) return@withContext false
        runCatching {
            val req = Request.Builder().url("$base/shutdown").get().build()
            fastClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun addTorrent(
        link: String,
        title: String,
        poster: String = "",
        category: String = "movie",
        saveToDb: Boolean = true
    ): TorrentStatus? = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("action", "add")
            put("link", link)
            put("title", title.replace("??", "?"))
            put("poster", poster)
            put("save_to_db", saveToDb)
            put("category", category)
        }.toString()

        runCatching {
            val req = Request.Builder()
                .url("$base/torrents")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    runCatching { Log.w(TAG, "addTorrent HTTP ${resp.code}") }
                    return@use null
                }
                val raw = resp.body?.string() ?: return@use null
                json.decodeFromString<TorrentStatus>(raw)
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "addTorrent failed: ${err::class.java.simpleName}: ${err.message}") }
        }.getOrNull()
    }

    suspend fun getTorrent(hash: String): TorrentStatus? = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("action", "get")
            put("hash", hash)
        }.toString()

        runCatching {
            val req = Request.Builder()
                .url("$base/torrents")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    runCatching { Log.w(TAG, "getTorrent HTTP ${resp.code} for $hash") }
                    return@use null
                }
                val raw = resp.body?.string() ?: return@use null
                json.decodeFromString<TorrentStatus>(raw)
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "getTorrent failed ($hash): ${err::class.java.simpleName}: ${err.message}") }
        }.getOrNull()
    }

    suspend fun dropTorrent(hash: String) = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank() || hash.isBlank()) return@withContext
        val body = buildJsonObject {
            put("action", "drop")
            put("hash", hash)
        }.toString()
        runCatching {
            val req = Request.Builder()
                .url("$base/torrents")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            fastClient.newCall(req).execute().close()
        }
    }

    suspend fun removeTorrent(hash: String) = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank() || hash.isBlank()) return@withContext
        val body = buildJsonObject {
            put("action", "rem")
            put("hash", hash)
        }.toString()
        runCatching {
            val req = Request.Builder()
                .url("$base/torrents")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            fastClient.newCall(req).execute().close()
        }
    }

    suspend fun listTorrents(): List<TorrentStatus> = withContext(Dispatchers.IO) {
        val base = config.baseUrl
        if (base.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("action", "list")
        }.toString()
        runCatching {
            val req = Request.Builder()
                .url("$base/torrents")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string() ?: return@use emptyList()
                json.decodeFromString<List<TorrentStatus>>(raw)
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "listTorrents failed: ${err::class.java.simpleName}: ${err.message}") }
        }.getOrDefault(emptyList())
    }

    suspend fun pruneOldTorrents(keepHash: String, maxKeep: Int = 8) = withContext(Dispatchers.IO) {
        runCatching {
            val all = listTorrents()
            if (all.size <= maxKeep) return@runCatching
            val toKeep = mutableSetOf<String>()
            if (keepHash.isNotBlank()) toKeep.add(keepHash.lowercase())
            all.sortedByDescending { it.timestamp }.forEach { item ->
                if (toKeep.size < maxKeep && item.hash.isNotBlank()) {
                    toKeep.add(item.hash.lowercase())
                }
            }
            all.filter { it.hash.isNotBlank() && it.hash.lowercase() !in toKeep }.forEach { old ->
                removeTorrent(old.hash)
            }
        }
    }

    suspend fun updateSettings(cacheMb: Int, connectionsLimit: Int): Boolean =
        withContext(Dispatchers.IO) {
            val base = config.baseUrl
            if (base.isBlank()) return@withContext false
            runCatching {
                val getBody = buildJsonObject { put("action", "get") }.toString()
                val getReq = Request.Builder()
                    .url("$base/settings")
                    .post(getBody.toRequestBody(jsonMediaType))
                    .build()
                val currentObj = client.newCall(getReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val raw = resp.body?.string() ?: return@use null
                    json.decodeFromString<JsonObject>(raw)
                } ?: return@runCatching false

                val updated = buildJsonObject {
                    currentObj.forEach { (k, v) ->
                        when (k) {
                            "CacheSize" -> put(k, JsonPrimitive(cacheMb.toLong() * 1024L * 1024L))
                            "ConnectionsLimit" -> put(k, JsonPrimitive(connectionsLimit))
                            else -> put(k, v)
                        }
                    }
                    if (!currentObj.containsKey("CacheSize")) {
                        put("CacheSize", cacheMb.toLong() * 1024L * 1024L)
                    }
                    if (!currentObj.containsKey("ConnectionsLimit")) {
                        put("ConnectionsLimit", connectionsLimit)
                    }
                }

                val setBody = buildJsonObject {
                    put("action", "set")
                    put("sets", updated)
                }.toString()
                val setReq = Request.Builder()
                    .url("$base/settings")
                    .post(setBody.toRequestBody(jsonMediaType))
                    .build()
                client.newCall(setReq).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }

    suspend fun triggerPreload(preloadUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(preloadUrl).get().build()
            preloadClient.newCall(req).execute().use { it.isSuccessful }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "triggerPreload failed: ${err::class.java.simpleName}: ${err.message}") }
        }.getOrDefault(false)
    }

    suspend fun fetchStat(statUrl: String): TorrentStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(statUrl).get().build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    runCatching { Log.w(TAG, "fetchStat HTTP ${resp.code}") }
                    return@use null
                }
                val raw = resp.body?.string() ?: return@use null
                json.decodeFromString<TorrentStatus>(raw)
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "fetchStat failed: ${err::class.java.simpleName}: ${err.message}") }
        }.getOrNull()
    }

    private fun encodedName(path: String): String {
        val fileName = path.substringAfterLast('/').substringAfterLast('\\').ifBlank { "video.mkv" }
        return URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
    }

    fun preloadUrl(path: String, hash: String, fileId: Int): String =
        "${config.baseUrl}/stream/${encodedName(path)}?link=$hash&index=$fileId&preload"

    fun statUrl(path: String, hash: String, fileId: Int): String =
        "${config.baseUrl}/stream/${encodedName(path)}?link=$hash&index=$fileId&stat"

    fun playUrl(path: String, hash: String, fileId: Int): String =
        "${config.baseUrl}/stream/${encodedName(path)}?link=$hash&index=$fileId&play"

    companion object {
        private const val TAG = "TorrServerClient"

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return when {
                trimmed.startsWith("https://", ignoreCase = true) -> "https://" + trimmed.substring(8)
                trimmed.startsWith("http://", ignoreCase = true) -> "http://" + trimmed.substring(7)
                else -> "http://$trimmed"
            }
        }
    }
}
