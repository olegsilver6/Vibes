package com.vibex.vibes.data.jacred

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JacRedClientTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Test
    fun isSerialCode_mapsMovieTo1AndSeriesTo2() {
        assertEquals(1, JacRedClient.isSerialCode(false))
        assertEquals(2, JacRedClient.isSerialCode(true))

        val tvUrl = JacRedClient.buildSearchUrl(
            baseUrl = "http://example.com/",
            query = "The Pitt",
            title = "Больница Питт",
            titleOriginal = "The Pitt",
            year = 2025,
            isSerialParam = JacRedClient.isSerialCode(true)
        )
        assertTrue(tvUrl.contains("is_serial=2"))
        assertTrue(tvUrl.contains("query=The+Pitt"))
        assertTrue(tvUrl.contains("year=2025"))

        val bareUrl = JacRedClient.buildSearchUrl(
            baseUrl = "http://example.com",
            query = "Dexter",
            title = "",
            titleOriginal = "",
            year = 0,
            isSerialParam = 0
        )
        assertEquals("http://example.com/api/v2.0/indexers/all/results?query=Dexter", bareUrl)
    }

    @Test
    fun decode_parsesRealJacRedJsonWithNumericSizeAndMissingFfprobe() {
        val raw = """
            {
              "Results": [
                {
                  "Tracker": "rutracker",
                  "Details": "https://rutracker.org/forum/viewtopic.php?t=6803905",
                  "Title": "Питт / Больница Питт / The Pitt / Сезон: 2 / WEB-DL 2160p",
                  "Size": 121021440983.5,
                  "PublishDate": "2026-08-30T01:45:00Z",
                  "Seeders": 24,
                  "Peers": 11,
                  "MagnetUri": "magnet:?xt=urn:btih:9E486EBC4B012577071043EDA3E82E9CB13760D3",
                  "info": {"quality": 2160}
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<JacRedResponse>(raw)
        assertEquals(1, parsed.results.size)
        val item = parsed.results[0]
        assertEquals("rutracker", item.tracker)
        assertEquals(121021440983L, item.size)
        assertEquals(24, item.seeders)
        assertNull(item.ffprobe)
    }
}
