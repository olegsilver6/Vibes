package com.vibex.vibes.data.tmdb

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class TmdbClientCacheTest {

    private fun fakeClient(handler: (String) -> String): Pair<OkHttpClient, ConcurrentHashMap<String, AtomicInteger>> {
        val counts = ConcurrentHashMap<String, AtomicInteger>()
        val ok = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val key = url.substringAfter("/3/").substringBefore("api_key=").trimEnd('?', '&')
                counts.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
                val body = handler(url)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()
        return ok to counts
    }

    @Test
    fun catalogCache_reusesFeedUntilTtlExpiresAndSeparatesByProxy() = runTest {
        var now = 1_000L
        var proxy = ""
        val (http, counts) = fakeClient {
            """{"page":1,"results":[{"id":1,"media_type":"movie","title":"A"}],"total_pages":1}"""
        }
        val tmdb = TmdbClient(
            proxyUrlProvider = { proxy },
            client = http,
            clockMs = { now }
        )

        val first = tmdb.popularMovies(page = 1, strict = false)
        val second = tmdb.popularMovies(page = 1, strict = false)
        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertEquals(1, counts["movie/popular?language=ru-RU&page=1"]?.get())

        // Changing proxy uses separate cache entry
        proxy = "https://proxy.example.com"
        tmdb.popularMovies(page = 1, strict = false)
        assertEquals(2, counts["movie/popular?language=ru-RU&page=1"]?.get())

        // After TTL expires, refetches
        now += 15L * 60_000L
        tmdb.popularMovies(page = 1, strict = false)
        assertEquals(3, counts["movie/popular?language=ru-RU&page=1"]?.get())
    }

    @Test
    fun singleFlight_deduplicatesTrendingAndFreshCalls() = runTest {
        val (http, counts) = fakeClient { url ->
            when {
                url.contains("trending/all/week") ->
                    """{"page":1,"results":[{"id":1,"media_type":"movie","title":"T1"}],"total_pages":1}"""
                url.contains("discover/movie") -> {
                    Thread.sleep(40)
                    """{"page":1,"results":[{"id":10,"title":"M1","poster_path":"/p.jpg","release_date":"2026-01-01","vote_count":500,"vote_average":7.5,"original_language":"en"}],"total_pages":1}"""
                }
                url.contains("discover/tv") -> {
                    Thread.sleep(40)
                    """{"page":1,"results":[{"id":20,"name":"S1","poster_path":"/s.jpg","first_air_date":"2026-01-01","vote_count":500,"vote_average":7.5,"original_language":"en"}],"total_pages":1}"""
                }
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        coroutineScope {
            val t = async { tmdb.trendingAll(strict = true) }
            val fm = async { tmdb.freshMovies(strict = true) }
            val fs = async { tmdb.freshSeries(strict = true) }
            awaitAll(t, fm, fs)
        }

        val totalDiscoverCalls = counts.entries
            .filter { it.key.startsWith("discover/movie") || it.key.startsWith("discover/tv") }
            .sumOf { it.value.get() }
        // 2 core/global calls for freshMovies + 2 core/global calls for freshSeries = 4 (not 8)
        assertEquals(4, totalDiscoverCalls)
    }

    @Test
    fun details_warmsLogoPathAndExternalIdsCache() = runTest {
        val (http, counts) = fakeClient { url ->
            when {
                url.contains("append_to_response=") ->
                    """
                    {
                      "id": 42,
                      "title": "Answer",
                      "images": {"logos": [{"file_path": "/logo_ru.png", "iso_639_1": "ru", "vote_average": 5.0}]},
                      "external_ids": {"imdb_id": "tt0042042"}
                    }
                    """.trimIndent()
                else -> "{}"
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val d = tmdb.details("movie", 42)
        assertEquals(42, d?.id)
        assertEquals("/logo_ru.png", tmdb.cachedLogoPath("movie", 42))
        assertEquals("/logo_ru.png", tmdb.logoPath("movie", 42))
        assertEquals("tt0042042", tmdb.externalIds("movie", 42))

        // Only the single details request should have hit the network
        assertEquals(1, counts.values.sumOf { it.get() })
    }
}
