package com.vibex.vibes.data.imdb

import android.content.Context
import android.util.Log
import com.vibex.vibes.data.net.TtlLruCache
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream

/**
 * Provides genuine IMDb ratings for movies, series, and individual episodes using IMDb's official
 * public dataset (`title.ratings.tsv.gz`). Delegates storage and lookups to [ImdbBinaryIndex].
 */
class ImdbRatingRepository(
    context: Context,
    private val tmdbClient: TmdbClient,
    baseHttpClient: OkHttpClient
) {
    private val filesDir: File = context.filesDir
    private val indexFile = File(filesDir, INDEX_FILE_NAME)
    private val tmpIndexFile = File(filesDir, "$INDEX_FILE_NAME.tmp")
    private val mapFile = File(filesDir, MAP_FILE_NAME)

    private val downloadClient = baseHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncStarted = AtomicBoolean(false)
    private val mapLock = Any()
    private val tmdbSemaphore = Semaphore(3)

    private val binaryIndex = ImdbBinaryIndex(indexFile)

    private val tmdbToImdb = ConcurrentHashMap<String, String>()
    private val pendingKeys = ConcurrentHashMap.newKeySet<String>()
    private val pendingWrites = ConcurrentLinkedQueue<Pair<String, String>>()
    @Volatile
    private var flushJob: Job? = null

    private val ratingValues = TtlLruCache<String, Double>(maxSize = MAX_CACHED_RATINGS, ttlMs = 0L)
    private val indexVersion = MutableStateFlow(0)
    private val ratingUpdates = MutableSharedFlow<Pair<String, Double>>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private fun publishRating(key: String, rating: Double) {
        val prev = ratingValues.get(key)
        ratingValues.put(key, rating)
        if (prev != rating) {
            ratingUpdates.tryEmit(key to rating)
        }
    }

    init {
        scope.launch {
            loadMapFromDisk()
            binaryIndex.open()
            recomputeAllRatings()
        }
    }

    fun startSync() {
        if (!syncStarted.compareAndSet(false, true)) return
        scope.launch {
            delay(15_000L)
            val ageMs = System.currentTimeMillis() - indexFile.lastModified()
            if (indexFile.exists() && indexFile.length() > ENTRY_BYTES && ageMs < REFRESH_INTERVAL_MS) {
                Log.i(TAG, "Using cached IMDb index (${binaryIndex.entryCount} entries, age=${ageMs / 3600_000L}h)")
                return@launch
            }
            refreshDataset()
        }
    }

    private suspend fun refreshDataset() = withContext(Dispatchers.IO) {
        try {
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            Log.i(TAG, "Downloading IMDb title.ratings.tsv.gz...")
            val req = Request.Builder()
                .url(DATASET_URL)
                .header("User-Agent", "VibesTV/1.0")
                .get()
                .build()
            val count = downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "IMDb dataset HTTP ${resp.code}")
                    return@withContext
                }
                val bodyStream = resp.body?.byteStream() ?: return@withContext
                GZIPInputStream(BufferedInputStream(bodyStream, 64 * 1024)).use { gz ->
                    BufferedReader(InputStreamReader(gz, Charsets.UTF_8), 64 * 1024).use { reader ->
                        ImdbBinaryIndex.buildFromReader(reader, tmpIndexFile)
                    }
                }
            }
            if (count <= 0) {
                tmpIndexFile.delete()
                Log.w(TAG, "IMDb dataset parsed 0 entries")
                return@withContext
            }
            binaryIndex.replaceWith(tmpIndexFile)
            Log.i(TAG, "IMDb ratings index ready (${binaryIndex.entryCount} entries, ${indexFile.length() / 1024} KB)")
            recomputeAllRatings()
        } catch (err: Throwable) {
            tmpIndexFile.delete()
            Log.w(TAG, "IMDb dataset sync failed: ${err::class.java.simpleName}: ${err.message}")
        }
    }

    fun cachedRating(key: String): Double? = ratingValues.get(key)

    fun cachedImdbId(key: String): String? = tmdbToImdb[key]

    fun observeRating(key: String): Flow<Double?> {
        val versionFlow = indexVersion.map { cachedRating(key) }
        val updateFlow = ratingUpdates
            .filter { it.first == key }
            .map<Pair<String, Double>, Double?> { it.second }
        return merge(versionFlow, updateFlow).distinctUntilChanged()
    }

    fun registerImdbId(key: String, imdbId: String?) {
        val clean = imdbId?.trim()?.takeIf { parseTconstNumber(it) > 0 } ?: return
        val prev = tmdbToImdb.put(key, clean)
        if (prev != clean) {
            persistMapEntry(key, clean)
        }
        scope.launch {
            lookupByImdbId(clean)?.let { rating ->
                publishRating(key, rating)
            }
        }
    }

    private fun registerImdbIdOnIo(key: String, imdbId: String?) {
        val clean = imdbId?.trim()?.takeIf { parseTconstNumber(it) > 0 } ?: return
        val prev = tmdbToImdb.put(key, clean)
        if (prev != clean) {
            persistMapEntry(key, clean)
        }
        lookupByImdbId(clean)?.let { rating ->
            publishRating(key, rating)
        }
    }

    fun requestTitleRating(mediaType: String, tmdbId: Int) {
        if (tmdbId <= 0) return
        val key = "$mediaType:$tmdbId"
        if (ratingValues.get(key) != null) return
        val existingImdb = tmdbToImdb[key]
        if (existingImdb != null) {
            if (!pendingKeys.add(key)) return
            scope.launch {
                try {
                    lookupByImdbId(existingImdb)?.let { r ->
                        publishRating(key, r)
                    }
                } finally {
                    pendingKeys.remove(key)
                }
            }
            return
        }
        if (!pendingKeys.add(key)) return
        scope.launch {
            try {
                val imdbId = tmdbSemaphore.withPermit {
                    tmdbClient.externalIds(mediaType, tmdbId)
                }
                if (imdbId != null) {
                    registerImdbIdOnIo(key, imdbId)
                }
            } finally {
                pendingKeys.remove(key)
            }
        }
    }

    fun requestSeasonEpisodeRatings(tvId: Int, seasonNumber: Int, episodes: List<TmdbEpisode>) {
        if (tvId <= 0 || episodes.isEmpty()) return
        scope.launch {
            val missing = episodes.filter { ep ->
                val key = episodeKey(tvId, seasonNumber, ep.episodeNumber)
                if (ratingValues.get(key) != null) {
                    false
                } else {
                    val existingImdb = tmdbToImdb[key]
                    if (existingImdb != null) {
                        lookupByImdbId(existingImdb)?.let { r ->
                            publishRating(key, r)
                        }
                        false
                    } else {
                        pendingKeys.add(key)
                    }
                }
            }
            if (missing.isEmpty()) return@launch
            try {
                coroutineScope {
                    missing.map { ep ->
                        async {
                            val key = episodeKey(tvId, seasonNumber, ep.episodeNumber)
                            try {
                                val imdbId = tmdbSemaphore.withPermit {
                                    tmdbClient.episodeExternalIds(tvId, seasonNumber, ep.episodeNumber)
                                }
                                if (imdbId != null) {
                                    registerImdbIdOnIo(key, imdbId)
                                }
                            } finally {
                                pendingKeys.remove(key)
                            }
                        }
                    }.awaitAll()
                }
            } catch (_: Throwable) {
                missing.forEach { pendingKeys.remove(episodeKey(tvId, seasonNumber, it.episodeNumber)) }
            }
        }
    }

    fun flushPendingWrites() {
        scope.launch {
            drainPendingWrites()
        }
    }

    private fun lookupByImdbId(imdbId: String): Double? {
        val target = parseTconstNumber(imdbId)
        if (target <= 0) return null
        return binaryIndex.lookup(target)
    }

    private fun recomputeAllRatings() {
        if (binaryIndex.entryCount <= 0L || tmdbToImdb.isEmpty()) return
        val targets = tmdbToImdb.entries.mapNotNull { (key, imdbId) ->
            val target = parseTconstNumber(imdbId)
            if (target > 0) key to target else null
        }
        val resolved = binaryIndex.lookupBatch(targets)
        for ((key, rating) in resolved) {
            ratingValues.put(key, rating)
        }
        indexVersion.update { it + 1 }
    }

    private fun loadMapFromDisk() {
        if (!mapFile.exists()) return
        var totalLines = 0
        runCatching {
            mapFile.forEachLine(Charsets.UTF_8) { line ->
                val tab = line.indexOf('\t')
                if (tab > 0 && tab + 1 < line.length) {
                    val key = line.substring(0, tab)
                    val imdbId = line.substring(tab + 1).trim()
                    if (parseTconstNumber(imdbId) > 0) {
                        tmdbToImdb[key] = imdbId
                        totalLines++
                    }
                }
            }
        }
        if (totalLines > tmdbToImdb.size + COMPACTION_THRESHOLD) {
            compactMapFile()
        }
    }

    private fun compactMapFile() {
        synchronized(mapLock) {
            runCatching {
                val tmpMap = File(filesDir, "$MAP_FILE_NAME.tmp")
                tmpMap.bufferedWriter(Charsets.UTF_8).use { w ->
                    for ((k, v) in tmdbToImdb) {
                        w.write(k)
                        w.write("\t")
                        w.write(v)
                        w.newLine()
                    }
                }
                if (!tmpMap.renameTo(mapFile)) {
                    tmpMap.copyTo(mapFile, overwrite = true)
                    tmpMap.delete()
                }
            }
        }
    }

    private fun persistMapEntry(key: String, imdbId: String) {
        pendingWrites.add(key to imdbId)
        synchronized(mapLock) {
            if (flushJob?.isActive == true) return
            flushJob = scope.launch {
                delay(5_000L)
                drainPendingWrites()
            }
        }
    }

    private fun drainPendingWrites() {
        val batch = ArrayList<Pair<String, String>>()
        while (true) {
            val item = pendingWrites.poll() ?: break
            batch.add(item)
        }
        synchronized(mapLock) {
            if (batch.isNotEmpty()) {
                runCatching {
                    FileOutputStream(mapFile, true).bufferedWriter(Charsets.UTF_8).use { w ->
                        for ((k, v) in batch) {
                            w.write(k)
                            w.write("\t")
                            w.write(v)
                            w.newLine()
                        }
                    }
                }
            }
            flushJob = null
        }
    }

    companion object {
        private const val TAG = "ImdbRatings"
        private const val DATASET_URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"
        private const val INDEX_FILE_NAME = "imdb_ratings.bin"
        private const val MAP_FILE_NAME = "tmdb_imdb_map.tsv"
        private const val REFRESH_INTERVAL_MS = 72L * 60L * 60L * 1000L // 72 hours
        private const val ENTRY_BYTES = 8L
        private const val MAX_CACHED_RATINGS = 2_000
        private const val COMPACTION_THRESHOLD = 100

        fun episodeKey(tvId: Int, seasonNumber: Int, episodeNumber: Int): String =
            "ep:$tvId:$seasonNumber:$episodeNumber"

        internal fun parseTconstNumber(tconst: String): Int =
            ImdbBinaryIndex.parseTconstNumber(tconst)

        internal fun packEntry(tconstNumber: Int, ratingTenths: Int): Long =
            ImdbBinaryIndex.packEntry(tconstNumber, ratingTenths)

        internal fun unpackTconst(packed: Long): Int =
            ImdbBinaryIndex.unpackTconst(packed)

        internal fun unpackRating(packed: Long): Double =
            ImdbBinaryIndex.unpackRating(packed)

        internal fun buildIndexFromTsv(tsv: String, outFile: File): Int =
            ImdbBinaryIndex.buildFromTsv(tsv, outFile)

        internal fun buildIndexFromReader(reader: BufferedReader, outFile: File): Int =
            ImdbBinaryIndex.buildFromReader(reader, outFile)

        internal fun searchIndexFile(file: File, targetTconst: Int): Double? =
            ImdbBinaryIndex.searchFile(file, targetTconst)
    }
}
