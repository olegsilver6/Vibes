package com.vibex.vibes.data.imdb

import android.content.Context
import android.util.Log
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Arrays
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt

/**
 * Provides genuine IMDb ratings for movies, series, and individual episodes using IMDb's official
 * public dataset (`title.ratings.tsv.gz`). Stored as a numerically-sorted compact binary file
 * (8 bytes/entry) queried via positional `FileChannel.read` binary search (0 KB heap overhead).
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
    private val indexLock = Any()
    private val mapLock = Any()
    private val tmdbSemaphore = Semaphore(3)

    @Volatile
    private var indexChannel: FileChannel? = null

    @Volatile
    private var indexRaf: RandomAccessFile? = null

    @Volatile
    private var indexCount: Long = 0L

    private val tmdbToImdb = ConcurrentHashMap<String, String>()
    private val pendingKeys = ConcurrentHashMap.newKeySet<String>()
    private val pendingWrites = ConcurrentLinkedQueue<Pair<String, String>>()
    @Volatile
    private var flushJob: Job? = null
    private val ratingValues = ConcurrentHashMap<String, Double>()
    private val ratingFlows = ConcurrentHashMap<String, MutableStateFlow<Double?>>()

    private fun flowFor(key: String): MutableStateFlow<Double?> =
        ratingFlows.getOrPut(key) { MutableStateFlow(ratingValues[key]) }

    private fun publishRating(key: String, rating: Double) {
        val prev = ratingValues.put(key, rating)
        if (prev != rating) {
            ratingFlows[key]?.value = rating
        }
    }

    init {
        scope.launch {
            loadMapFromDisk()
            openExistingIndex()
            recomputeAllRatings()
        }
    }

    fun startSync() {
        if (!syncStarted.compareAndSet(false, true)) return
        scope.launch {
            delay(15_000L)
            val ageMs = System.currentTimeMillis() - indexFile.lastModified()
            if (indexFile.exists() && indexFile.length() > 8L && ageMs < REFRESH_INTERVAL_MS) {
                Log.i(TAG, "Using cached IMDb index ($indexCount entries, age=${ageMs / 3600_000L}h)")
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
                        buildIndexFromReader(reader, tmpIndexFile)
                    }
                }
            }
            if (count <= 0) {
                tmpIndexFile.delete()
                Log.w(TAG, "IMDb dataset parsed 0 entries")
                return@withContext
            }
            synchronized(indexLock) {
                closeIndexLocked()
                if (indexFile.exists()) indexFile.delete()
                if (!tmpIndexFile.renameTo(indexFile)) {
                    tmpIndexFile.copyTo(indexFile, overwrite = true)
                    tmpIndexFile.delete()
                }
                openExistingIndexLocked()
            }
            Log.i(TAG, "IMDb ratings index ready ($indexCount entries, ${indexFile.length() / 1024} KB)")
            recomputeAllRatings()
        } catch (err: Throwable) {
            tmpIndexFile.delete()
            Log.w(TAG, "IMDb dataset sync failed: ${err::class.java.simpleName}: ${err.message}")
        }
    }

    fun cachedRating(key: String): Double? = ratingValues[key]

    fun observeRating(key: String): Flow<Double?> = flowFor(key)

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

    fun requestTitleRating(mediaType: String, tmdbId: Int) {
        if (tmdbId <= 0) return
        val key = "$mediaType:$tmdbId"
        if (ratingValues.containsKey(key)) return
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
                    registerImdbId(key, imdbId)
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
                if (ratingValues.containsKey(key)) {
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
                                    registerImdbId(key, imdbId)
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

    private fun lookupByImdbId(imdbId: String): Double? {
        val target = parseTconstNumber(imdbId)
        if (target <= 0) return null
        val ch = indexChannel ?: return null
        val count = indexCount
        if (count <= 0L) return null
        return synchronized(indexLock) {
            val currentCh = indexChannel ?: return@synchronized null
            searchIndex(currentCh, indexCount, target)
        }
    }

    private fun recomputeAllRatings() {
        val ch = indexChannel ?: return
        if (indexCount <= 0L || tmdbToImdb.isEmpty()) return
        val resolved = HashMap<String, Double>(tmdbToImdb.size)
        synchronized(indexLock) {
            val currentCh = indexChannel ?: return
            val count = indexCount
            for ((key, imdbId) in tmdbToImdb) {
                val target = parseTconstNumber(imdbId)
                if (target > 0) {
                    searchIndex(currentCh, count, target)?.let { resolved[key] = it }
                }
            }
        }
        for ((key, rating) in resolved) {
            publishRating(key, rating)
        }
    }

    private fun openExistingIndex() {
        synchronized(indexLock) {
            openExistingIndexLocked()
        }
    }

    private fun openExistingIndexLocked() {
        if (!indexFile.exists() || indexFile.length() < ENTRY_BYTES) {
            indexChannel = null
            indexRaf = null
            indexCount = 0L
            return
        }
        runCatching {
            val raf = RandomAccessFile(indexFile, "r")
            indexRaf = raf
            indexChannel = raf.channel
            indexCount = raf.length() / ENTRY_BYTES
        }.onFailure { err ->
            Log.w(TAG, "Failed opening IMDb index: ${err.message}")
            closeIndexLocked()
        }
    }

    private fun closeIndexLocked() {
        runCatching { indexChannel?.close() }
        runCatching { indexRaf?.close() }
        indexChannel = null
        indexRaf = null
        indexCount = 0L
    }

    private fun loadMapFromDisk() {
        if (!mapFile.exists()) return
        runCatching {
            mapFile.forEachLine(Charsets.UTF_8) { line ->
                val tab = line.indexOf('\t')
                if (tab > 0 && tab + 1 < line.length) {
                    val key = line.substring(0, tab)
                    val imdbId = line.substring(tab + 1).trim()
                    if (parseTconstNumber(imdbId) > 0) {
                        tmdbToImdb[key] = imdbId
                    }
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
                val batch = ArrayList<Pair<String, String>>()
                while (true) {
                    val item = pendingWrites.poll() ?: break
                    batch.add(item)
                }
                if (batch.isEmpty()) return@launch
                synchronized(mapLock) {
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
                    flushJob = null
                }
            }
        }
    }

    companion object {
        private const val TAG = "ImdbRatings"
        private const val DATASET_URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"
        private const val INDEX_FILE_NAME = "imdb_ratings.bin"
        private const val MAP_FILE_NAME = "tmdb_imdb_map.tsv"
        private const val REFRESH_INTERVAL_MS = 72L * 60L * 60L * 1000L // 72 hours
        private const val ENTRY_BYTES = 8L

        fun episodeKey(tvId: Int, seasonNumber: Int, episodeNumber: Int): String =
            "ep:$tvId:$seasonNumber:$episodeNumber"

        internal fun parseTconstNumber(tconst: String): Int {
            val s = tconst.trim()
            if (s.length < 3 || (s[0] != 't' && s[0] != 'T') || (s[1] != 't' && s[1] != 'T')) return -1
            var value = 0L
            for (i in 2 until s.length) {
                val c = s[i]
                if (c !in '0'..'9') return -1
                value = value * 10L + (c - '0')
                if (value > Int.MAX_VALUE) return -1
            }
            return if (value > 0L) value.toInt() else -1
        }

        internal fun packEntry(tconstNumber: Int, ratingTenths: Int): Long =
            (tconstNumber.toLong() shl 8) or (ratingTenths.coerceIn(0, 100).toLong() and 0xFFL)

        internal fun unpackTconst(packed: Long): Int =
            (packed ushr 8).toInt()

        internal fun unpackRating(packed: Long): Double =
            (packed and 0xFFL).toInt() / 10.0

        internal fun buildIndexFromTsv(tsv: String, outFile: File): Int =
            tsv.reader().buffered().use { reader -> buildIndexFromReader(reader, outFile) }

        internal fun buildIndexFromReader(reader: BufferedReader, outFile: File): Int {
            var entries = LongArray(262_144)
            var size = 0

            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty() || line.startsWith("tconst")) continue
                val t1 = line.indexOf('\t')
                if (t1 <= 2) continue
                val t2 = line.indexOf('\t', t1 + 1)
                val ratingStr = if (t2 > t1) line.substring(t1 + 1, t2) else line.substring(t1 + 1)

                val num = parseTconstNumber(line.substring(0, t1))
                if (num <= 0) continue
                val r = ratingStr.toDoubleOrNull() ?: continue
                if (r <= 0.0 || r > 10.0) continue
                val tenths = (r * 10.0).roundToInt().coerceIn(1, 100)

                if (size == entries.size) {
                    entries = entries.copyOf(entries.size + (entries.size shr 1))
                }
                entries[size++] = packEntry(num, tenths)
            }

            if (size == 0) return 0
            // Numeric sort by packed value guarantees exact binary search order even across 7- vs 8-digit IDs
            Arrays.sort(entries, 0, size)

            DataOutputStream(BufferedOutputStream(FileOutputStream(outFile), 64 * 1024)).use { out ->
                for (i in 0 until size) {
                    out.writeLong(entries[i])
                }
            }
            return size
        }

        internal fun searchIndex(channel: FileChannel, entryCount: Long, targetTconst: Int): Double? {
            if (targetTconst <= 0 || entryCount <= 0L) return null
            val buf = ByteBuffer.allocate(8)
            var low = 0L
            var high = entryCount - 1L
            while (low <= high) {
                val mid = (low + high) ushr 1
                buf.clear()
                val read = channel.read(buf, mid * ENTRY_BYTES)
                if (read != 8) return null
                buf.flip()
                val packed = buf.long
                val id = unpackTconst(packed)
                when {
                    id < targetTconst -> low = mid + 1L
                    id > targetTconst -> high = mid - 1L
                    else -> return unpackRating(packed)
                }
            }
            return null
        }

        internal fun searchIndexFile(file: File, targetTconst: Int): Double? {
            if (!file.exists() || file.length() < ENTRY_BYTES) return null
            RandomAccessFile(file, "r").use { raf ->
                return searchIndex(raf.channel, raf.length() / ENTRY_BYTES, targetTconst)
            }
        }
    }
}
