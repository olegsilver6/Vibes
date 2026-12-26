package com.vibex.vibes

import com.vibex.vibes.data.imdb.ImdbBinaryIndex
import com.vibex.vibes.data.imdb.ImdbRatingRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ImdbRatingRepositoryTest {

    @Test
    fun parseTconstNumber_validAndInvalid() {
        assertEquals(3032476, ImdbRatingRepository.parseTconstNumber("tt3032476"))
        assertEquals(10000000, ImdbRatingRepository.parseTconstNumber("tt10000000"))
        assertEquals(3464768, ImdbRatingRepository.parseTconstNumber("TT3464768"))
        assertEquals(-1, ImdbRatingRepository.parseTconstNumber("nm12345"))
        assertEquals(-1, ImdbRatingRepository.parseTconstNumber("tt0"))
        assertEquals(-1, ImdbRatingRepository.parseTconstNumber("ttabc"))
        assertEquals(-1, ImdbRatingRepository.parseTconstNumber(""))
    }

    @Test
    fun packAndUnpack_roundTripsExactRating() {
        val packed = ImdbRatingRepository.packEntry(32561670, 89)
        assertEquals(32561670, ImdbRatingRepository.unpackTconst(packed))
        assertEquals(8.9, ImdbRatingRepository.unpackRating(packed), 0.001)
    }

    @Test
    fun buildIndexAndSearch_handlesUnsortedMixedLengthsAndMalformedLines() {
        val tsv = """
            tconst	averageRating	numVotes
            tt10000000	7.2	100
            tt3464768	8.4	37779
            badline
            tt31938062	8.9	183151
            tt3032476	9.0	883776
            tt9999999	not_a_number	5
            tt111111	0.0	0
        """.trimIndent()

        val tmp = File.createTempFile("imdb_test_", ".bin")
        try {
            val count = ImdbRatingRepository.buildIndexFromTsv(tsv, tmp)
            assertEquals(4, count)
            assertEquals(9.0, ImdbRatingRepository.searchIndexFile(tmp, 3032476)!!, 0.001)
            assertEquals(8.4, ImdbRatingRepository.searchIndexFile(tmp, 3464768)!!, 0.001)
            assertEquals(8.9, ImdbRatingRepository.searchIndexFile(tmp, 31938062)!!, 0.001)
            assertEquals(7.2, ImdbRatingRepository.searchIndexFile(tmp, 10000000)!!, 0.001)
            assertNull(ImdbRatingRepository.searchIndexFile(tmp, 9999999))
            assertNull(ImdbRatingRepository.searchIndexFile(tmp, 111111))
            assertNull(ImdbRatingRepository.searchIndexFile(tmp, 12345))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun parseRatingTenthsRange_parsesAndRoundsZeroAlloc() {
        assertEquals(72, ImdbBinaryIndex.parseRatingTenthsRange("7.2", 0, 3))
        assertEquals(100, ImdbBinaryIndex.parseRatingTenthsRange("10.0", 0, 4))
        assertEquals(80, ImdbBinaryIndex.parseRatingTenthsRange("8", 0, 1))
        assertEquals(85, ImdbBinaryIndex.parseRatingTenthsRange("8.45", 0, 4))
        assertEquals(72, ImdbBinaryIndex.parseRatingTenthsRange("  7.2  ", 0, 7))
        assertEquals(-1, ImdbBinaryIndex.parseRatingTenthsRange("0.0", 0, 3))
        assertEquals(-1, ImdbBinaryIndex.parseRatingTenthsRange("10.1", 0, 4))
        assertEquals(-1, ImdbBinaryIndex.parseRatingTenthsRange("not_a_number", 0, 12))
        assertEquals(-1, ImdbBinaryIndex.parseRatingTenthsRange("", 0, 0))
    }

    @Test
    fun sparsePageIndex_searchesAcrossMultiplePagesAndBoundaries() {
        val total = 5_000
        val tsv = buildString {
            appendLine("tconst\taverageRating\tnumVotes")
            for (i in total downTo 1) {
                val id = i * 2
                val rating = ((i % 90) + 10) / 10.0
                appendLine("tt$id\t$rating\t100")
            }
        }
        val tmp = File.createTempFile("imdb_sparse_", ".bin")
        try {
            val count = ImdbBinaryIndex.buildFromTsv(tsv, tmp)
            assertEquals(total, count)
            ImdbBinaryIndex(tmp).use { index ->
                assertTrue(index.open())
                val probeIndices = listOf(1, 2047, 2048, 2049, 4095, 4096, 4097, total)
                for (i in probeIndices) {
                    val expected = ((i % 90) + 10) / 10.0
                    assertEquals("Mismatch at i=$i", expected, index.lookup(i * 2)!!, 0.001)
                }
                assertNull(index.lookup(1)) // smaller than first entry
                assertNull(index.lookup(3)) // missing odd id
                assertNull(index.lookup(total * 2 + 2)) // larger than last entry
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun binaryIndex_lookupBatchAndConcurrentReads() {
        val total = 4_500
        val tsv = buildString {
            appendLine("tconst\taverageRating\tnumVotes")
            for (i in 1..total) {
                val rating = ((i % 80) + 20) / 10.0
                appendLine("tt${i * 10}\t$rating\t50")
            }
        }
        val tmp = File.createTempFile("imdb_batch_", ".bin")
        val pool = Executors.newFixedThreadPool(4)
        try {
            ImdbBinaryIndex.buildFromTsv(tsv, tmp)
            ImdbBinaryIndex(tmp).use { index ->
                assertTrue(index.open())
                val batch = index.lookupBatch(
                    listOf(
                        "last" to 45_000,
                        "missing" to 15,
                        "first" to 10,
                        "mid" to 22_000
                    )
                )
                assertEquals(3, batch.size)
                assertEquals(2.1, batch["first"]!!, 0.001)
                assertEquals(6.0, batch["mid"]!!, 0.001)
                assertEquals(4.0, batch["last"]!!, 0.001)

                val tasks = (1..4).map { threadIdx ->
                    Callable {
                        for (k in threadIdx..total step 25) {
                            val expected = ((k % 80) + 20) / 10.0
                            assertEquals(expected, index.lookup(k * 10)!!, 0.001)
                        }
                        true
                    }
                }
                val results = pool.invokeAll(tasks).map { it.get() }
                assertTrue(results.all { it })
            }
        } finally {
            pool.shutdownNow()
            tmp.delete()
        }
    }
}
