package com.vibex.vibes

import com.vibex.vibes.data.tmdb.CatalogFilterConfig
import com.vibex.vibes.data.tmdb.TmdbCatalogFilter
import com.vibex.vibes.data.tmdb.TmdbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TmdbCatalogFilterTest {

    private val today = LocalDate.of(2026, 12, 23)

    private fun movie(
        id: Int,
        lang: String = "en",
        votes: Int = 1000,
        rating: Double = 7.5,
        date: String = "2026-10-01",
        genres: List<Int> = listOf(28),
        poster: String? = "/poster.jpg"
    ) = TmdbItem(
        id = id,
        mediaType = "movie",
        title = "Movie $id",
        originalLanguage = lang,
        voteCount = votes,
        voteAverage = rating,
        releaseDate = date,
        genreIds = genres,
        posterPath = poster
    )

    private fun tv(
        id: Int,
        lang: String = "en",
        votes: Int = 500,
        rating: Double = 7.8,
        date: String = "2025-05-10",
        genres: List<Int> = listOf(18),
        poster: String? = "/poster.jpg"
    ) = TmdbItem(
        id = id,
        mediaType = "tv",
        name = "Show $id",
        originalLanguage = lang,
        voteCount = votes,
        voteAverage = rating,
        firstAirDate = date,
        genreIds = genres,
        posterPath = poster
    )

    @Test
    fun strictFilter_rejectsUnreleasedAndTooFreshMovies() {
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(1, date = "2026-12-25"), today))
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(2, date = "2026-12-03"), today))
        assertTrue(TmdbCatalogFilter.isAcceptableStrict(movie(3, date = "2026-12-02"), today))
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(4, date = ""), today))
    }

    @Test
    fun strictFilter_filtersNicheForeignButKeepsGlobalHits() {
        val nicheTurkish = tv(10, lang = "tr", votes = 45, rating = 8.1)
        val nicheKorean = tv(11, lang = "ko", votes = 120, rating = 7.4)
        val squidGame = tv(12, lang = "ko", votes = 18000, rating = 7.8)
        val lowVoteRussian = movie(13, lang = "ru", votes = 20, rating = 7.0)
        val solidFrench = movie(14, lang = "fr", votes = 420, rating = 6.9)
        val koreanHitMovie = movie(15, lang = "ko", votes = 3500, rating = 8.2)

        assertFalse(TmdbCatalogFilter.isAcceptableStrict(nicheTurkish, today))
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(nicheKorean, today))
        assertTrue(TmdbCatalogFilter.isAcceptableStrict(squidGame, today))
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(lowVoteRussian, today))
        assertTrue(TmdbCatalogFilter.isAcceptableStrict(solidFrench, today))
        assertTrue(TmdbCatalogFilter.isAcceptableStrict(koreanHitMovie, today))
    }

    @Test
    fun strictFilter_rejectsExcludedGenresAndMissingPosters() {
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(tv(20, genres = listOf(10767)), today)) // Talk
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(tv(21, genres = listOf(10764)), today)) // Reality
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(tv(22, genres = listOf(10766)), today)) // Soap
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(tv(23, genres = listOf(10762)), today)) // Kids
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(24, genres = listOf(99)), today)) // Documentary
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(25, genres = listOf(10770)), today)) // TV Movie
        assertFalse(TmdbCatalogFilter.isAcceptableStrict(movie(26, poster = null), today))
    }

    @Test
    fun mergeAndInterleave_deduplicateAndRespectLimit() {
        val m1 = movie(1)
        val m2 = movie(2)
        val m3 = movie(3)
        val t1 = tv(1)
        val t2 = tv(2)

        val merged = TmdbCatalogFilter.mergeUnique(listOf(m1, m2), listOf(m2, m3, t1), limit = 3)
        assertEquals(listOf("movie:1", "movie:2", "movie:3"), merged.map { it.mediaKey })

        val interleaved = TmdbCatalogFilter.interleaveUnique(listOf(m1, m2, m3), listOf(t1, t2, t1), limit = 5)
        assertEquals(listOf("movie:1", "tv:1", "movie:2", "tv:2", "movie:3"), interleaved.map { it.mediaKey })
    }

    @Test
    fun configAndFilterConstants_staySynchronizedAndDaysAgoWorks() {
        assertEquals(CatalogFilterConfig.CORE_LANGUAGES, TmdbCatalogFilter.CORE_LANGUAGES)
        assertEquals(CatalogFilterConfig.EXCLUDED_MOVIE_GENRES, TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES)
        assertEquals(CatalogFilterConfig.EXCLUDED_TV_GENRES, TmdbCatalogFilter.EXCLUDED_TV_GENRES)
        assertEquals(CatalogFilterConfig.MOVIE_RELEASE_LAG_DAYS, TmdbCatalogFilter.MOVIE_RELEASE_LAG_DAYS)
        assertEquals("2025-12-23", TmdbCatalogFilter.oneYearAgoDate(today))
        assertEquals("2026-12-16", TmdbCatalogFilter.daysAgoDate(7L, today))
    }
}
