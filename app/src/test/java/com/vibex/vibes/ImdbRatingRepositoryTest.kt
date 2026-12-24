package com.vibex.vibes

import com.vibex.vibes.data.imdb.ImdbRatingRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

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
}
