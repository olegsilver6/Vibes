package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.tmdb.TmdbTvAirStatus
import java.time.LocalDate

data class ContinueWatchingItem(
    val history: WatchHistoryEntity,
    val displaySeason: Int,
    val displayEpisode: Int,
    val displayProgressPercent: Int
) {
    val mediaKey: String get() = history.mediaKey
    val mediaType: String get() = history.mediaType
    val tmdbId: Int get() = history.tmdbId
    val title: String get() = history.title
    val backdropPath: String? get() = history.backdropPath
    val posterPath: String? get() = history.posterPath
}

object ContinueWatchingResolver {
    internal fun currentIsoDate(): String = LocalDate.now().toString()

    fun latestAiredEpisode(
        airStatus: TmdbTvAirStatus,
        todayIso: String = currentIsoDate()
    ): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        val last = airStatus.lastEpisodeToAir
        if (last != null && last.seasonNumber > 0 && last.episodeNumber > 0 &&
            (last.airDate.isNullOrBlank() || last.airDate <= todayIso)
        ) {
            best = last.seasonNumber to last.episodeNumber
        }
        val next = airStatus.nextEpisodeToAir
        if (next != null && next.seasonNumber > 0 && next.episodeNumber > 0 &&
            !next.airDate.isNullOrBlank() && next.airDate <= todayIso
        ) {
            val candidate = next.seasonNumber to next.episodeNumber
            if (best == null || compareEpisodes(candidate, best) > 0) {
                best = candidate
            }
        }
        return best
    }

    fun findNextAiredUnwatchedEpisode(
        airStatus: TmdbTvAirStatus?,
        afterSeason: Int,
        afterEpisode: Int,
        watchedEpisodes: Set<Pair<Int, Int>>,
        todayIso: String = currentIsoDate()
    ): Pair<Int, Int>? {
        if (airStatus == null || afterSeason <= 0 || afterEpisode <= 0) return null
        val latestAired = latestAiredEpisode(airStatus, todayIso)
        val regularSeasons = airStatus.seasons
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }

        val airedCounts = LinkedHashMap<Int, Int>()
        for (season in regularSeasons) {
            val airedCount = when {
                latestAired != null -> when {
                    season.seasonNumber < latestAired.first -> season.episodeCount
                    season.seasonNumber == latestAired.first -> latestAired.second
                    else -> 0
                }
                airStatus.nextEpisodeToAir != null -> 0
                season.airDate.isNullOrBlank() || season.airDate <= todayIso -> season.episodeCount
                else -> 0
            }
            if (airedCount > 0) {
                airedCounts[season.seasonNumber] = airedCount
            }
        }
        if (latestAired != null && latestAired.first !in airedCounts) {
            airedCounts[latestAired.first] = latestAired.second
        }

        val orderedSeasons = airedCounts.entries.sortedBy { it.key }
        for ((seasonNum, count) in orderedSeasons) {
            if (seasonNum < afterSeason) continue
            val startEp = if (seasonNum == afterSeason) afterEpisode + 1 else 1
            for (epNum in startEp..count) {
                val candidate = seasonNum to epNum
                if (candidate !in watchedEpisodes) {
                    return candidate
                }
            }
        }
        return null
    }

    fun needsAirStatusCheck(
        history: WatchHistoryEntity,
        watchedEpisodes: Set<Pair<Int, Int>> = emptySet()
    ): Boolean {
        if (history.mediaType != "tv" || history.lastSeason <= 0 || history.lastEpisode <= 0) {
            return false
        }
        if (history.progressPercent >= PlaybackCompletion.WATCHED_PERCENT) {
            return true
        }
        if (PlaybackCompletion.hasStartedMeaningfully(history.positionMs, history.durationMs)) {
            return false
        }
        return watchedEpisodes.isNotEmpty() && !isAheadOfWatched(history.lastSeason, history.lastEpisode, watchedEpisodes)
    }

    fun resolveItem(
        history: WatchHistoryEntity,
        watchedEpisodes: Set<Pair<Int, Int>>,
        airStatus: TmdbTvAirStatus?,
        todayIso: String = currentIsoDate()
    ): ContinueWatchingItem? {
        if (history.mediaType != "tv") {
            if (!PlaybackCompletion.hasStartedMeaningfully(history.positionMs, history.durationMs) ||
                history.progressPercent >= PlaybackCompletion.MOVIE_WATCHED_PERCENT
            ) {
                return null
            }
            return ContinueWatchingItem(
                history = history,
                displaySeason = 0,
                displayEpisode = 0,
                displayProgressPercent = history.progressPercent
            )
        }

        if (history.lastSeason <= 0 || history.lastEpisode <= 0) {
            if (!PlaybackCompletion.hasStartedMeaningfully(history.positionMs, history.durationMs) ||
                history.progressPercent >= PlaybackCompletion.WATCHED_PERCENT
            ) {
                return null
            }
            return ContinueWatchingItem(
                history = history,
                displaySeason = 0,
                displayEpisode = 0,
                displayProgressPercent = history.progressPercent
            )
        }

        // Variant A: priority to currently unfinished episode (including re-watch in progress)
        if (history.progressPercent < PlaybackCompletion.WATCHED_PERCENT) {
            if (PlaybackCompletion.hasStartedMeaningfully(history.positionMs, history.durationMs) ||
                isAheadOfWatched(history.lastSeason, history.lastEpisode, watchedEpisodes)
            ) {
                return ContinueWatchingItem(
                    history = history,
                    displaySeason = history.lastSeason,
                    displayEpisode = history.lastEpisode,
                    displayProgressPercent = history.progressPercent
                )
            }
            if (watchedEpisodes.isEmpty()) {
                return null
            }
            val maxWatched = watchedEpisodes.maxWith(EPISODE_COMPARATOR)
            val (nextSeason, nextEpisode) = findNextAiredUnwatchedEpisode(
                airStatus = airStatus,
                afterSeason = maxWatched.first,
                afterEpisode = maxWatched.second,
                watchedEpisodes = watchedEpisodes,
                todayIso = todayIso
            ) ?: return null

            return ContinueWatchingItem(
                history = history,
                displaySeason = nextSeason,
                displayEpisode = nextEpisode,
                displayProgressPercent = 0
            )
        }

        val effectiveWatched = watchedEpisodes + (history.lastSeason to history.lastEpisode)
        val (nextSeason, nextEpisode) = findNextAiredUnwatchedEpisode(
            airStatus = airStatus,
            afterSeason = history.lastSeason,
            afterEpisode = history.lastEpisode,
            watchedEpisodes = effectiveWatched,
            todayIso = todayIso
        ) ?: return null

        return ContinueWatchingItem(
            history = history,
            displaySeason = nextSeason,
            displayEpisode = nextEpisode,
            displayProgressPercent = 0
        )
    }

    private val EPISODE_COMPARATOR = Comparator<Pair<Int, Int>> { a, b -> compareEpisodes(a, b) }

    private fun isAheadOfWatched(
        season: Int,
        episode: Int,
        watchedEpisodes: Set<Pair<Int, Int>>
    ): Boolean = watchedEpisodes.isNotEmpty() &&
        compareEpisodes(season to episode, watchedEpisodes.maxWith(EPISODE_COMPARATOR)) > 0

    private fun compareEpisodes(a: Pair<Int, Int>, b: Pair<Int, Int>): Int {
        val seasonCmp = a.first.compareTo(b.first)
        return if (seasonCmp != 0) seasonCmp else a.second.compareTo(b.second)
    }
}
