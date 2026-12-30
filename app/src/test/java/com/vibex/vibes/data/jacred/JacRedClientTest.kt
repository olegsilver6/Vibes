package com.vibex.vibes.data.jacred

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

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

    @Test
    fun search_cachesNonEmptyResultsWithTtlAndDeduplicatesConcurrentCalls() = runTest {
        var now = 1_000L
        val calls = AtomicInteger(0)
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val count = calls.incrementAndGet()
                Thread.sleep(30)
                val body = """
                    {
                      "Results": [
                        {
                          "Tracker": "rutracker",
                          "Title": "Movie $count",
                          "Seeders": 10,
                          "Size": 1000,
                          "MagnetUri": "magnet:?xt=urn:btih:9E486EBC4B012577071043EDA3E82E9CB13760D3"
                        }
                      ]
                    }
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val client = JacRedClient(
            baseUrlProvider = { "http://jac.local" },
            client = ok,
            clockMs = { now }
        )

        val concurrent = coroutineScope {
            (1..3).map {
                async { client.search("Фильм", "Movie", 2024, isSerial = false) }
            }.awaitAll()
        }
        assertEquals(1, calls.get())
        assertTrue(concurrent.all { it.size == 1 })

        // Cached hit
        client.search("Фильм", "Movie", 2024, isSerial = false)
        assertEquals(1, calls.get())

        // After 4 min TTL expires -> refetches
        now += 4L * 60_000L
        client.search("Фильм", "Movie", 2024, isSerial = false)
        assertEquals(2, calls.get())
    }

    @Test
    fun search_doesNotCacheEmptyResults() = runTest {
        val calls = AtomicInteger(0)
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                calls.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Results":[]}""".toResponseBody())
                    .build()
            }
            .build()

        val client = JacRedClient(baseUrlProvider = { "http://jac.local" }, client = ok)
        assertTrue(client.search("Missing", "", 0, isSerial = false).isEmpty())
        assertTrue(client.search("Missing", "", 0, isSerial = false).isEmpty())
        // 3 fallback queries per search() * 2 searches = 6
        assertEquals(6, calls.get())
    }

    @Test
    fun search_acceptsAnyTrackerAndSkipsMissingLinks() = runTest {
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val body = """
                    {
                      "Results": [
                        {
                          "Tracker": "custom-indexer",
                          "Title": "Movie A",
                          "Seeders": 5,
                          "Size": 1000,
                          "MagnetUri": "magnet:?xt=urn:btih:9E486EBC4B012577071043EDA3E82E9CB13760D3"
                        },
                        {
                          "Tracker": "",
                          "Title": "Movie B",
                          "Seeders": 3,
                          "Size": 2000,
                          "Link": "http://jac.local/item/2"
                        },
                        {
                          "Tracker": "another-indexer",
                          "Title": "Movie Without Link",
                          "Seeders": 10,
                          "Size": 3000
                        }
                      ]
                    }
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val client = JacRedClient(baseUrlProvider = { "http://jac.local" }, client = ok)
        val results = client.search("Movie", "Movie", 2024, isSerial = false)

        assertEquals(listOf("Movie A", "Movie B"), results.map { it.title })
    }
}
