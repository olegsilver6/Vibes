package com.vibex.vibes.data.skip

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class SkipIntroClientTest {

    @Test
    fun parsesIntroDbSegmentsWithMsAndSec() {
        val raw = """
            {
              "imdb_id":"tt0944947",
              "season":2,
              "episode":6,
              "intro":{"start_sec":6,"end_sec":109,"start_ms":6000,"end_ms":109000},
              "recap":null,
              "outro":{"start_sec":3158,"end_sec":3242,"start_ms":3158000,"end_ms":3242000}
            }
        """.trimIndent()
        val (segs, noIntro) = SkipIntroClient.parseIntroDb(raw)
        assertFalse(noIntro)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_158_000L, 3_242_000L), segs[1])
    }

    @Test
    fun parsesIntroDbNoIntroFlag() {
        val raw = """
            {
              "imdb_id":"tt0903747",
              "intro":null,
              "outro":{"start_ms":3431000,"end_ms":3500000},
              "no_intro":true
            }
        """.trimIndent()
        val (segs, noIntro) = SkipIntroClient.parseIntroDb(raw)
        assertTrue(noIntro)
        assertEquals(1, segs.size)
        assertEquals(SkipSegmentType.OUTRO, segs[0].type)
    }

    @Test
    fun parsesSkipDbFormat() {
        val raw = """
            {
              "segments":{
                "intro":{"start_ms":0,"end_ms":116600},
                "recap":null,
                "outro":{"start_ms":3162000,"end_ms":3242400}
              }
            }
        """.trimIndent()
        val segs = SkipIntroClient.parseSkipDb(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 0L, 116_600L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_162_000L, 3_242_400L), segs[1])
    }

    @Test
    fun parsesIntroHaterArray() {
        val raw = """
            [{"start":6,"end":109,"label":"Intro"},{"start":3158,"end":3242,"label":"Outro"}]
        """.trimIndent()
        val segs = SkipIntroClient.parseIntroHater(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_158_000L, 3_242_000L), segs[1])
    }

    @Test
    fun activeAtRespectsSegmentBoundaries() {
        val intro = SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L)
        assertFalse(intro.isActiveAt(5_999L))
        assertTrue(intro.isActiveAt(6_000L))
        assertTrue(intro.isActiveAt(50_000L))
        assertTrue(intro.isActiveAt(107_499L))
        assertFalse(intro.isActiveAt(107_500L))
        assertFalse(intro.isActiveAt(120_000L))
    }

    @Test
    fun parsesTheIntroDbFormatWithNullBounds() {
        val raw = """
            {
              "tmdb_id":1399,
              "type":"tv",
              "season":2,
              "episode":2,
              "intro":[{"start_ms":null,"end_ms":113860}],
              "credits":[{"start_ms":3129780,"end_ms":null}]
            }
        """.trimIndent()
        val segs = SkipIntroClient.parseTheIntroDb(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 0L, 113_860L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_129_780L, Long.MAX_VALUE), segs[1])
        assertTrue(segs[1].isActiveAt(3_150_000L))
    }

    @Test
    fun fetchSegments_mergesAllProvidersByPriorityAndCachesResult() = runTest {
        val totalCalls = AtomicInteger(0)
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                totalCalls.incrementAndGet()
                val host = chain.request().url.host
                val body = when (host) {
                    "api.introdb.app" -> """{"intro":{"start_ms":10000,"end_ms":90000}}"""
                    "api.skipdb.tv" -> """{"segments":{"intro":{"start_ms":1000,"end_ms":50000},"recap":{"start_ms":0,"end_ms":15000}}}"""
                    "api.theintrodb.org" -> """{"credits":[{"start_ms":2000000,"end_ms":2100000}]}"""
                    "introhater.com" -> """[{"start":1,"end":80,"label":"Intro"}]"""
                    else -> "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val client = SkipIntroClient(ok)
        val first = client.fetchSegments("tt0944947", season = 1, episode = 1, tmdbId = 1399)
        assertEquals(4, totalCalls.get())
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 10_000L, 90_000L), first.first { it.type == SkipSegmentType.INTRO })
        assertEquals(SkipSegment(SkipSegmentType.RECAP, 0L, 15_000L), first.first { it.type == SkipSegmentType.RECAP })
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 2_000_000L, 2_100_000L), first.first { it.type == SkipSegmentType.OUTRO })

        // Cached hit -> no new network calls
        val second = client.fetchSegments("tt0944947", season = 1, episode = 1, tmdbId = 1399)
        assertEquals(first, second)
        assertEquals(4, totalCalls.get())
    }

    @Test
    fun fetchSegments_respectsIntroDbNoIntroAndDoesNotCacheNetworkErrors() = runTest {
        val noIntroClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val host = chain.request().url.host
                val body = when (host) {
                    "api.introdb.app" -> """{"no_intro":true,"outro":{"start_ms":1800000,"end_ms":1860000}}"""
                    "api.skipdb.tv" -> """{"segments":{"intro":{"start_ms":1000,"end_ms":40000}}}"""
                    else -> "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()
        val segs = SkipIntroClient(noIntroClient).fetchSegments("tt0903747", season = 1, episode = 2)
        assertEquals(1, segs.size)
        assertEquals(SkipSegmentType.OUTRO, segs[0].type)

        val failCalls = AtomicInteger(0)
        val failingClient = OkHttpClient.Builder()
            .addInterceptor {
                failCalls.incrementAndGet()
                throw IOException("offline")
            }
            .build()
        val client = SkipIntroClient(failingClient)
        assertTrue(client.fetchSegments("tt1234567", season = 1, episode = 1).isEmpty())
        val afterFirst = failCalls.get()
        assertTrue(client.fetchSegments("tt1234567", season = 1, episode = 1).isEmpty())
        assertTrue(failCalls.get() > afterFirst)
    }

    @Test
    fun fetchSegments_sendsDurationToSkipDbAndSeparatesCacheByDurationBucket() = runTest {
        val skipDbQueries = mutableListOf<String>()
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url
                if (url.host == "api.skipdb.tv") {
                    skipDbQueries.add(url.encodedQuery.orEmpty())
                }
                val body = if (url.host == "api.skipdb.tv") {
                    if (url.queryParameter("duration") == "3300") {
                        """{"segments":{"recap":{"start_ms":0,"end_ms":90000},"intro":{"start_ms":90000,"end_ms":195000}}}"""
                    } else {
                        """{"segments":{"intro":{"start_ms":0,"end_ms":105000}}}"""
                    }
                } else "{}"
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val client = SkipIntroClient(ok)
        val webDl = client.fetchSegments("tt0944947", season = 3, episode = 1, durationSec = 3300, tmdbId = 1399)
        val bluRay = client.fetchSegments("tt0944947", season = 3, episode = 1, durationSec = 3200, tmdbId = 1399)

        assertEquals(2, skipDbQueries.size)
        assertTrue(skipDbQueries[0].contains("duration=3300"))
        assertTrue(skipDbQueries[1].contains("duration=3200"))
        assertTrue(webDl.any { it.type == SkipSegmentType.RECAP })
        assertTrue(bluRay.none { it.type == SkipSegmentType.RECAP })
    }
}
