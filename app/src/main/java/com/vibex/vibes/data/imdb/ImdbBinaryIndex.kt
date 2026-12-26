package com.vibex.vibes.data.imdb

import android.util.Log
import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Arrays
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.min

/**
 * Compact numerically-sorted binary index of IMDb ratings (8 bytes/entry)
 * with a tiny sparse in-memory page directory (~12 KB for ~1.5M entries).
 *
 * Reads use a [ReentrantReadWriteLock] read lock and a thread-local 16 KB page buffer,
 * turning every lookup into at most a single positional `FileChannel.read`.
 */
internal class ImdbBinaryIndex(private val indexFile: File) : Closeable {

    private val rwLock = ReentrantReadWriteLock()
    private var raf: RandomAccessFile? = null
    private var channel: FileChannel? = null

    @Volatile
    var entryCount: Long = 0L
        private set

    private var pageMinTconsts: IntArray = EMPTY_INT_ARRAY

    private val pageBufferLocal = object : ThreadLocal<ByteBuffer>() {
        override fun initialValue(): ByteBuffer = ByteBuffer.allocate(PAGE_BYTES)
    }

    fun open(): Boolean = rwLock.write {
        openLocked()
    }

    fun replaceWith(tmpFile: File): Boolean = rwLock.write {
        closeLocked()
        if (indexFile.exists()) indexFile.delete()
        if (!tmpFile.renameTo(indexFile)) {
            tmpFile.copyTo(indexFile, overwrite = true)
            tmpFile.delete()
        }
        openLocked()
    }

    override fun close() {
        rwLock.write {
            closeLocked()
        }
    }

    private fun openLocked(): Boolean {
        closeLocked()
        if (!indexFile.exists() || indexFile.length() < ENTRY_BYTES) {
            return false
        }
        return runCatching {
            val file = RandomAccessFile(indexFile, "r")
            val ch = file.channel
            val count = file.length() / ENTRY_BYTES
            val pageCount = ((count + ENTRIES_PER_PAGE - 1L) / ENTRIES_PER_PAGE).toInt()
            val mins = IntArray(pageCount)
            val headerBuf = ByteBuffer.allocate(ENTRY_BYTES)
            for (page in 0 until pageCount) {
                headerBuf.clear()
                val offset = page.toLong() * ENTRIES_PER_PAGE * ENTRY_BYTES
                val read = readFully(ch, headerBuf, offset)
                if (read != ENTRY_BYTES) {
                    throw IllegalStateException("Truncated IMDb index page $page")
                }
                headerBuf.flip()
                mins[page] = unpackTconst(headerBuf.long)
            }
            raf = file
            channel = ch
            entryCount = count
            pageMinTconsts = mins
            true
        }.getOrElse { err ->
            runCatching { Log.w(TAG, "Failed opening IMDb index: ${err.message}") }
            closeLocked()
            false
        }
    }

    private fun closeLocked() {
        runCatching { channel?.close() }
        runCatching { raf?.close() }
        channel = null
        raf = null
        entryCount = 0L
        pageMinTconsts = EMPTY_INT_ARRAY
    }

    fun lookup(targetTconst: Int): Double? {
        if (targetTconst <= 0) return null
        return rwLock.read {
            val ch = channel ?: return@read null
            val mins = pageMinTconsts
            val count = entryCount
            if (count <= 0L || mins.isEmpty()) return@read null

            val page = findCandidatePage(mins, targetTconst)
            if (page < 0) return@read null

            val buf = pageBufferLocal.get() ?: ByteBuffer.allocate(PAGE_BYTES)
            val loadedEntries = loadPage(ch, count, page, buf)
            if (loadedEntries <= 0) return@read null
            binarySearchPageBuffer(buf, loadedEntries, targetTconst)
        }
    }

    fun lookupBatch(targets: List<Pair<String, Int>>): Map<String, Double> {
        if (targets.isEmpty()) return emptyMap()
        return rwLock.read {
            val ch = channel ?: return@read emptyMap()
            val mins = pageMinTconsts
            val count = entryCount
            if (count <= 0L || mins.isEmpty()) return@read emptyMap()

            val sorted = targets
                .filter { it.second > 0 }
                .sortedBy { it.second }
            if (sorted.isEmpty()) return@read emptyMap()

            val buf = pageBufferLocal.get() ?: ByteBuffer.allocate(PAGE_BYTES)
            val result = HashMap<String, Double>(sorted.size)
            var loadedPage = -1
            var loadedEntries = 0

            for ((key, tconst) in sorted) {
                val page = findCandidatePage(mins, tconst)
                if (page < 0) continue
                if (page != loadedPage) {
                    loadedEntries = loadPage(ch, count, page, buf)
                    loadedPage = page
                }
                if (loadedEntries > 0) {
                    binarySearchPageBuffer(buf, loadedEntries, tconst)?.let { rating ->
                        result[key] = rating
                    }
                }
            }
            result
        }
    }

    private fun loadPage(ch: FileChannel, totalEntries: Long, page: Int, buf: ByteBuffer): Int {
        val startEntry = page.toLong() * ENTRIES_PER_PAGE
        val remaining = (totalEntries - startEntry).coerceAtLeast(0L)
        val entriesInPage = min(remaining, ENTRIES_PER_PAGE.toLong()).toInt()
        if (entriesInPage <= 0) return 0
        val bytesToRead = entriesInPage * ENTRY_BYTES
        buf.clear()
        buf.limit(bytesToRead)
        val read = runCatching {
            readFully(ch, buf, startEntry * ENTRY_BYTES)
        }.getOrDefault(-1)
        if (read != bytesToRead) return 0
        buf.flip()
        return entriesInPage
    }

    companion object {
        private const val TAG = "ImdbBinaryIndex"
        const val ENTRY_BYTES = 8
        const val ENTRIES_PER_PAGE = 2_048 // 16 KB page
        const val PAGE_BYTES = ENTRIES_PER_PAGE * ENTRY_BYTES
        private val EMPTY_INT_ARRAY = IntArray(0)

        private fun readFully(ch: FileChannel, buf: ByteBuffer, startOffset: Long): Int {
            var pos = startOffset
            var total = 0
            while (buf.hasRemaining()) {
                val r = ch.read(buf, pos)
                if (r <= 0) break
                pos += r
                total += r
            }
            return total
        }

        private fun findCandidatePage(pageMins: IntArray, targetTconst: Int): Int {
            if (pageMins.isEmpty() || targetTconst < pageMins[0]) return -1
            var low = 0
            var high = pageMins.size - 1
            var candidate = 0
            while (low <= high) {
                val mid = (low + high) ushr 1
                val minVal = pageMins[mid]
                when {
                    minVal <= targetTconst -> {
                        candidate = mid
                        low = mid + 1
                    }
                    else -> high = mid - 1
                }
            }
            return candidate
        }

        private fun binarySearchPageBuffer(buf: ByteBuffer, entryCount: Int, targetTconst: Int): Double? {
            var low = 0
            var high = entryCount - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                val packed = buf.getLong(mid * ENTRY_BYTES)
                val id = unpackTconst(packed)
                when {
                    id < targetTconst -> low = mid + 1
                    id > targetTconst -> high = mid - 1
                    else -> return unpackRating(packed)
                }
            }
            return null
        }

        fun parseTconstNumber(tconst: String): Int =
            parseTconstRange(tconst, 0, tconst.length)

        fun parseTconstRange(s: CharSequence, startIdx: Int, endIdx: Int): Int {
            var start = startIdx
            var end = endIdx
            while (start < end && s[start] <= ' ') start++
            while (end > start && s[end - 1] <= ' ') end--
            if (end - start < 3) return -1
            val c0 = s[start]
            val c1 = s[start + 1]
            if ((c0 != 't' && c0 != 'T') || (c1 != 't' && c1 != 'T')) return -1
            var value = 0L
            for (i in (start + 2) until end) {
                val c = s[i]
                if (c !in '0'..'9') return -1
                value = value * 10L + (c - '0')
                if (value > Int.MAX_VALUE) return -1
            }
            return if (value > 0L) value.toInt() else -1
        }

        /**
         * Zero-allocation parser for IMDb rating strings (e.g. "7.2", "10.0", "8", "8.45")
         * converting strictly positive values <= 10.0 to tenths (1..100). Returns -1 if invalid.
         */
        fun parseRatingTenthsRange(s: CharSequence, startIdx: Int, endIdx: Int): Int {
            var start = startIdx
            var end = endIdx
            while (start < end && s[start] <= ' ') start++
            while (end > start && s[end - 1] <= ' ') end--
            if (start >= end) return -1

            var intPart = 0
            var fracDigit1 = -1
            var fracDigit2 = -1
            var hasAnyNonZeroFrac = false
            var sawDot = false
            var sawIntDigit = false

            for (i in start until end) {
                val c = s[i]
                if (c == '.') {
                    if (sawDot) return -1
                    sawDot = true
                    continue
                }
                if (c !in '0'..'9') return -1
                val d = c - '0'
                if (!sawDot) {
                    sawIntDigit = true
                    intPart = intPart * 10 + d
                    if (intPart > 10) return -1
                } else {
                    if (fracDigit1 < 0) fracDigit1 = d
                    else if (fracDigit2 < 0) fracDigit2 = d
                    if (d != 0) hasAnyNonZeroFrac = true
                }
            }

            if (!sawIntDigit) return -1
            if (intPart == 10 && hasAnyNonZeroFrac) return -1
            val f1 = if (fracDigit1 >= 0) fracDigit1 else 0
            val f2 = if (fracDigit2 >= 0) fracDigit2 else 0
            if (intPart == 0 && !hasAnyNonZeroFrac) return -1

            val rounded = intPart * 10 + f1 + if (f2 >= 5) 1 else 0
            return rounded.coerceIn(1, 100)
        }

        fun packEntry(tconstNumber: Int, ratingTenths: Int): Long =
            (tconstNumber.toLong() shl 8) or (ratingTenths.coerceIn(0, 100).toLong() and 0xFFL)

        fun unpackTconst(packed: Long): Int =
            (packed ushr 8).toInt()

        fun unpackRating(packed: Long): Double =
            (packed and 0xFFL).toInt() / 10.0

        fun buildFromTsv(tsv: String, outFile: File): Int =
            tsv.reader().buffered().use { reader -> buildFromReader(reader, outFile) }

        fun buildFromReader(reader: BufferedReader, outFile: File): Int {
            var entries = LongArray(262_144)
            var size = 0

            while (true) {
                val line = reader.readLine() ?: break
                val len = line.length
                if (len < 5) continue
                val t1 = line.indexOf('\t')
                if (t1 <= 2 || t1 + 1 >= len) continue
                val num = parseTconstRange(line, 0, t1)
                if (num <= 0) continue

                val t2 = line.indexOf('\t', t1 + 1)
                val rEnd = if (t2 > t1) t2 else len
                val tenths = parseRatingTenthsRange(line, t1 + 1, rEnd)
                if (tenths <= 0) continue

                if (size == entries.size) {
                    entries = entries.copyOf(entries.size + (entries.size shr 1))
                }
                entries[size++] = packEntry(num, tenths)
            }

            if (size == 0) return 0
            Arrays.sort(entries, 0, size)

            FileOutputStream(outFile).channel.use { out ->
                val writeBuf = ByteBuffer.allocate(64 * 1024)
                for (i in 0 until size) {
                    if (writeBuf.remaining() < ENTRY_BYTES) {
                        writeBuf.flip()
                        while (writeBuf.hasRemaining()) out.write(writeBuf)
                        writeBuf.clear()
                    }
                    writeBuf.putLong(entries[i])
                }
                if (writeBuf.position() > 0) {
                    writeBuf.flip()
                    while (writeBuf.hasRemaining()) out.write(writeBuf)
                }
            }
            return size
        }

        fun searchFile(file: File, targetTconst: Int): Double? {
            if (!file.exists() || file.length() < ENTRY_BYTES) return null
            ImdbBinaryIndex(file).use { index ->
                if (!index.open()) return null
                return index.lookup(targetTconst)
            }
        }
    }
}
