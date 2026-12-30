package com.vibex.vibes.data.tmdb

import java.time.LocalDate

/**
 * Pure filtering and merging utilities for curating TMDB catalog feeds.
 * All threshold constants live in [CatalogFilterConfig].
 */
object TmdbCatalogFilter {
    val CORE_LANGUAGES: Set<String> = CatalogFilterConfig.CORE_LANGUAGES
    val CORE_LANGUAGES_PARAM: String = CatalogFilterConfig.CORE_LANGUAGES_PARAM

    val EXCLUDED_MOVIE_GENRES: Set<Int> = CatalogFilterConfig.EXCLUDED_MOVIE_GENRES
    val EXCLUDED_MOVIE_GENRES_PARAM: String = CatalogFilterConfig.EXCLUDED_MOVIE_GENRES_PARAM

    val EXCLUDED_TV_GENRES: Set<Int> = CatalogFilterConfig.EXCLUDED_TV_GENRES
    val EXCLUDED_TV_GENRES_PARAM: String = CatalogFilterConfig.EXCLUDED_TV_GENRES_PARAM

    const val MOVIE_RELEASE_LAG_DAYS: Long = CatalogFilterConfig.MOVIE_RELEASE_LAG_DAYS
    const val DIGITAL_RELEASE_TYPES_PARAM: String = CatalogFilterConfig.DIGITAL_RELEASE_TYPES_PARAM

    fun movieCutoffDate(today: LocalDate = LocalDate.now()): String =
        today.minusDays(MOVIE_RELEASE_LAG_DAYS).toString()

    fun tvCutoffDate(today: LocalDate = LocalDate.now()): String =
        today.toString()

    fun daysAgoDate(days: Long, today: LocalDate = LocalDate.now()): String =
        today.minusDays(days).toString()

    fun oneYearAgoDate(today: LocalDate = LocalDate.now()): String =
        daysAgoDate(CatalogFilterConfig.FRESH_LOOKBACK_DAYS, today)

    fun isAcceptableStrict(item: TmdbItem, today: LocalDate = LocalDate.now()): Boolean {
        if (item.posterPath.isNullOrBlank()) return false

        val isTv = item.isTv
        val rawDate = (if (isTv) item.firstAirDate else item.releaseDate)?.trim().orEmpty()
        if (rawDate.length < 10) return false
        val cutoff = if (isTv) tvCutoffDate(today) else movieCutoffDate(today)
        if (rawDate.take(10) > cutoff) return false

        val excludedGenres = if (isTv) EXCLUDED_TV_GENRES else EXCLUDED_MOVIE_GENRES
        if (item.genreIds.any { it in excludedGenres }) return false

        val rule = CatalogFilterConfig.TRENDING
        val lang = item.originalLanguage?.lowercase().orEmpty()
        return if (lang in CORE_LANGUAGES) {
            if (isTv) {
                item.voteCount >= rule.coreTvMinVotes && item.voteAverage >= rule.coreTvMinRating
            } else {
                item.voteCount >= rule.coreMovieMinVotes && item.voteAverage >= rule.coreMovieMinRating
            }
        } else {
            if (isTv) {
                item.voteCount >= rule.globalTvMinVotes && item.voteAverage >= rule.globalTvMinRating
            } else {
                item.voteCount >= rule.globalMovieMinVotes && item.voteAverage >= rule.globalMovieMinRating
            }
        }
    }

    fun mergeUnique(
        primary: List<TmdbItem>,
        secondary: List<TmdbItem>,
        limit: Int = CatalogFilterConfig.PAGE_ITEM_LIMIT
    ): List<TmdbItem> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<TmdbItem>(limit.coerceAtLeast(0))
        for (item in primary) {
            if (seen.add(item.mediaKey)) {
                result.add(item)
                if (result.size >= limit) return result
            }
        }
        for (item in secondary) {
            if (seen.add(item.mediaKey)) {
                result.add(item)
                if (result.size >= limit) return result
            }
        }
        return result
    }

    fun interleaveUnique(
        first: List<TmdbItem>,
        second: List<TmdbItem>,
        limit: Int = CatalogFilterConfig.PAGE_ITEM_LIMIT
    ): List<TmdbItem> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<TmdbItem>(limit.coerceAtLeast(0))
        val maxLen = maxOf(first.size, second.size)
        for (i in 0 until maxLen) {
            first.getOrNull(i)?.let { item ->
                if (seen.add(item.mediaKey)) {
                    result.add(item)
                    if (result.size >= limit) return result
                }
            }
            second.getOrNull(i)?.let { item ->
                if (seen.add(item.mediaKey)) {
                    result.add(item)
                    if (result.size >= limit) return result
                }
            }
        }
        return result
    }
}
