package com.vibex.vibes.data.tmdb

import java.time.LocalDate

/**
 * Pure filtering and merging utilities for curating TMDB catalog feeds.
 */
object TmdbCatalogFilter {
    val CORE_LANGUAGES: Set<String> = linkedSetOf("en", "ru", "fr", "de", "es", "it", "sv", "no", "da")
    val CORE_LANGUAGES_PARAM: String = CORE_LANGUAGES.joinToString("|")

    val EXCLUDED_MOVIE_GENRES: Set<Int> = linkedSetOf(99, 10770)
    val EXCLUDED_MOVIE_GENRES_PARAM: String = EXCLUDED_MOVIE_GENRES.joinToString(",")

    val EXCLUDED_TV_GENRES: Set<Int> = linkedSetOf(99, 10762, 10763, 10764, 10766, 10767)
    val EXCLUDED_TV_GENRES_PARAM: String = EXCLUDED_TV_GENRES.joinToString(",")

    const val MOVIE_RELEASE_LAG_DAYS: Long = 45L
    const val DIGITAL_RELEASE_TYPES_PARAM: String = "4|5"

    fun movieCutoffDate(today: LocalDate = LocalDate.now()): String =
        today.minusDays(MOVIE_RELEASE_LAG_DAYS).toString()

    fun tvCutoffDate(today: LocalDate = LocalDate.now()): String =
        today.toString()

    fun oneYearAgoDate(today: LocalDate = LocalDate.now()): String =
        today.minusDays(365L).toString()

    fun isAcceptableStrict(item: TmdbItem, today: LocalDate = LocalDate.now()): Boolean {
        if (item.posterPath.isNullOrBlank()) return false

        val isTv = item.isTv
        val rawDate = (if (isTv) item.firstAirDate else item.releaseDate)?.trim().orEmpty()
        if (rawDate.length < 10) return false
        val cutoff = if (isTv) tvCutoffDate(today) else movieCutoffDate(today)
        if (rawDate.take(10) > cutoff) return false

        val excludedGenres = if (isTv) EXCLUDED_TV_GENRES else EXCLUDED_MOVIE_GENRES
        if (item.genreIds.any { it in excludedGenres }) return false

        val lang = item.originalLanguage?.lowercase().orEmpty()
        return if (lang in CORE_LANGUAGES) {
            if (isTv) {
                item.voteCount >= 80 && item.voteAverage >= 6.2
            } else {
                item.voteCount >= 150 && item.voteAverage >= 6.0
            }
        } else {
            if (isTv) {
                item.voteCount >= 1000 && item.voteAverage >= 7.2
            } else {
                item.voteCount >= 1500 && item.voteAverage >= 7.2
            }
        }
    }

    fun mergeUnique(
        primary: List<TmdbItem>,
        secondary: List<TmdbItem>,
        limit: Int = 20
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
        limit: Int = 20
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
