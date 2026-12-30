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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

        // Just before TTL expires, still hits cache
        now += TmdbClient.CATALOG_CACHE_TTL_MS - 1L
        tmdb.popularMovies(page = 1, strict = false)
        assertEquals(2, counts["movie/popular?language=ru-RU&page=1"]?.get())

        // After TTL expires, refetches
        now += 1L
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
        // 1 call for freshMovies + 1 call for freshSeries = 2 (not 4)
        assertEquals(2, totalDiscoverCalls)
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

    @Test
    fun fetchCatalogFeed_cachesPagesIndependently() = runTest {
        val (http, counts) = fakeClient { url ->
            val p = if (url.contains("page=2")) 2 else 1
            """{"page":$p,"results":[{"id":$p,"media_type":"movie","title":"M$p"}],"total_pages":5}"""
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val p1a = tmdb.fetchCatalogFeed(CatalogFeeds.POPULAR_MOVIES, page = 1, strict = false)
        val p1b = tmdb.fetchCatalogFeed(CatalogFeeds.POPULAR_MOVIES, page = 1, strict = false)
        val p2 = tmdb.fetchCatalogFeed(CatalogFeeds.POPULAR_MOVIES, page = 2, strict = false)

        assertEquals(listOf("movie:1"), p1a.map { it.mediaKey })
        assertEquals(listOf("movie:1"), p1b.map { it.mediaKey })
        assertEquals(listOf("movie:2"), p2.map { it.mediaKey })
        assertEquals(1, counts["movie/popular?language=ru-RU&page=1"]?.get())
        assertEquals(1, counts["movie/popular?language=ru-RU&page=2"]?.get())
    }

    @Test
    fun animationAll_interleavesMoviesAndSeriesWithoutLanguageFilter() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            when {
                url.contains("discover/movie") ->
                    """{"page":1,"results":[{"id":101,"title":"Anime Film","poster_path":"/a.jpg"}],"total_pages":1}"""
                url.contains("discover/tv") ->
                    """{"page":1,"results":[{"id":202,"name":"Anime Show","poster_path":"/b.jpg"}],"total_pages":1}"""
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.fetchCatalogFeed(CatalogFeeds.ANIMATION_ALL, page = 1, strict = true)

        assertEquals(listOf("movie:101", "tv:202"), items.map { it.mediaKey })
        assertTrue(requestedUrls.any { it.contains("discover/movie") && it.contains("with_genres=16") })
        assertTrue(requestedUrls.any { it.contains("discover/tv") && it.contains("with_genres=16") })
        assertFalse(requestedUrls.any { it.contains("with_original_language=") })
    }

    @Test
    fun documentaryAll_includesDocumentaryGenreWithoutExcluding99() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            when {
                url.contains("discover/movie") ->
                    """{"page":1,"results":[{"id":301,"title":"Doc Film","poster_path":"/d1.jpg"}],"total_pages":1}"""
                url.contains("discover/tv") ->
                    """{"page":1,"results":[{"id":402,"name":"Doc Series","poster_path":"/d2.jpg"}],"total_pages":1}"""
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.fetchCatalogFeed(CatalogFeeds.DOCUMENTARY_ALL, page = 1, strict = true)

        assertEquals(listOf("movie:301", "tv:402"), items.map { it.mediaKey })
        assertTrue(requestedUrls.any { it.contains("discover/movie") && it.contains("with_genres=99") })
        assertTrue(requestedUrls.any { it.contains("discover/tv") && it.contains("with_genres=99") })
        for (url in requestedUrls) {
            val withoutGenres = url.substringAfter("without_genres=", "").substringBefore("&")
            val excludedSet = withoutGenres.split(",").filter { it.isNotBlank() }.toSet()
            assertFalse("Genre 99 must not be excluded in $url", "99" in excludedSet)
        }
    }

    @Test
    fun trendingAll_page2DoesNotTriggerFreshFallback() = runTest {
        val (http, counts) = fakeClient { url ->
            when {
                url.contains("trending/all/week") ->
                    """{"page":2,"results":[{"id":1,"media_type":"movie","title":"T1","poster_path":"/p.jpg","release_date":"2020-01-01","vote_count":500,"vote_average":7.5,"original_language":"en"}],"total_pages":5}"""
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.trendingAll(page = 2, strict = true)

        assertEquals(1, items.size)
        val discoverCalls = counts.entries
            .filter { it.key.startsWith("discover/") }
            .sumOf { it.value.get() }
        assertEquals(0, discoverCalls)
    }

    @Test
    fun popularAndTopRated_omitLanguageFilterAndReleaseLag() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            """{"page":1,"results":[{"id":1,"title":"Item","poster_path":"/p.jpg"}],"total_pages":1}"""
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        tmdb.popularMovies(page = 1, strict = true)
        tmdb.popularSeries(page = 1, strict = true)
        tmdb.topRatedMovies(page = 1, strict = true)
        tmdb.topRatedSeries(page = 1, strict = true)

        assertEquals(4, requestedUrls.size)
        for (url in requestedUrls) {
            assertFalse("with_original_language must be omitted in $url", url.contains("with_original_language="))
            assertFalse("primary_release_date.lte must be omitted in $url", url.contains("primary_release_date.lte="))
        }
        val popularMovieUrl = requestedUrls.first { it.contains("discover/movie") && !it.contains("vote_average.desc") }
        assertTrue(popularMovieUrl.contains("with_release_type=4|5"))
    }

    @Test
    fun documentaryTopic_spaceSendsKeywordsAndGenre99() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            when {
                url.contains("discover/movie") ->
                    """{"page":1,"results":[{"id":501,"title":"Apollo 11","poster_path":"/ap.jpg"}],"total_pages":1}"""
                url.contains("discover/tv") ->
                    """{"page":1,"results":[{"id":601,"name":"Cosmos","poster_path":"/co.jpg"}],"total_pages":1}"""
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.fetchCatalogFeed(CatalogFeeds.docTopicAll(2), page = 1, strict = true)

        assertEquals(listOf("movie:501", "tv:601"), items.map { it.mediaKey })
        assertEquals(2, requestedUrls.size)
        for (url in requestedUrls) {
            assertTrue("Expected with_genres=99 in $url", url.contains("with_genres=99"))
            assertTrue("Expected space keyword 9882 in $url", url.contains("with_keywords=") && url.contains("9882"))
            val withoutGenres = url.substringAfter("without_genres=", "").substringBefore("&")
            val excludedSet = withoutGenres.split(",").filter { it.isNotBlank() }.toSet()
            assertFalse("Genre 99 must not be excluded in $url", "99" in excludedSet)
        }
    }

    @Test
    fun animationKids_sendsKidsGenreAndCertification() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            when {
                url.contains("discover/movie") ->
                    """{"page":1,"results":[{"id":701,"title":"WALL-E","poster_path":"/w.jpg"}],"total_pages":1}"""
                url.contains("discover/tv") ->
                    """{"page":1,"results":[{"id":801,"name":"Doraemon","poster_path":"/d.jpg"}],"total_pages":1}"""
                else -> """{"page":1,"results":[],"total_pages":1}"""
            }
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.fetchCatalogFeed(CatalogFeeds.ANIM_KIDS_ALL, page = 1, strict = true)

        assertEquals(listOf("movie:701", "tv:801"), items.map { it.mediaKey })
        val movieUrl = requestedUrls.first { it.contains("discover/movie") }
        val tvUrl = requestedUrls.first { it.contains("discover/tv") }
        assertTrue(movieUrl.contains("with_genres=16,10751"))
        assertTrue(movieUrl.contains("certification_country=US"))
        assertTrue(movieUrl.contains("certification.lte=G"))
        assertTrue(tvUrl.contains("with_genres=16,10762"))
    }

    @Test
    fun animationAnime_filtersJapaneseLanguage() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            """{"page":1,"results":[{"id":901,"name":"Attack on Titan","poster_path":"/a.jpg"}],"total_pages":1}"""
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        val items = tmdb.fetchCatalogFeed(CatalogFeeds.ANIM_ANIME_SERIES, page = 1, strict = true)

        assertEquals(listOf("tv:901"), items.map { it.mediaKey })
        assertEquals(1, requestedUrls.size)
        val url = requestedUrls.first()
        assertTrue(url.contains("discover/tv"))
        assertTrue(url.contains("with_genres=16"))
        assertTrue(url.contains("with_original_language=ja"))
    }

    @Test
    fun discoverByGenre_excludesAnimationForNonAnimationGenresInBothModes() = runTest {
        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (http, _) = fakeClient { url ->
            requestedUrls.add(url)
            """{"page":1,"results":[{"id":1,"title":"Item","poster_path":"/p.jpg"}],"total_pages":1}"""
        }
        val tmdb = TmdbClient(proxyUrlProvider = { "" }, client = http)

        tmdb.discoverByGenre("movie", 14, strict = true)   // Фэнтези
        tmdb.discoverByGenre("tv", 9648, strict = true)    // Детективы
        tmdb.discoverByGenre("movie", 14, strict = false)
        tmdb.discoverByGenre("tv", 9648, strict = false)

        val nonAnimUrls = requestedUrls.toList()
        assertEquals(4, nonAnimUrls.size)
        for (url in nonAnimUrls) {
            val withoutGenres = url.substringAfter("without_genres=", "").substringBefore("&")
            val excludedSet = withoutGenres.split(",").filter { it.isNotBlank() }.toSet()
            assertTrue("Expected genre 16 excluded in $url", "16" in excludedSet)
        }

        requestedUrls.clear()
        tmdb.discoverByGenre("movie", 16, strict = true)
        tmdb.discoverByGenre("tv", 16, strict = true)
        assertEquals(2, requestedUrls.size)
        for (url in requestedUrls) {
            val withoutGenres = url.substringAfter("without_genres=", "").substringBefore("&")
            val excludedSet = withoutGenres.split(",").filter { it.isNotBlank() }.toSet()
            assertFalse("Genre 16 must not be excluded in $url", "16" in excludedSet)
            assertFalse("with_original_language must be omitted for animation in $url", url.contains("with_original_language="))
        }
    }
}
