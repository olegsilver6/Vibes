package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.data.tmdb.TmdbSeason
import com.vibex.vibes.data.tmdb.TmdbTvAirStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueWatchingResolverTest {

    private val today = "2026-12-28"

    private fun movieHistory(
        positionMs: Long = 120_000L,
        progressPercent: Int = 45
    ) = WatchHistoryEntity(
        mediaKey = "movie:100",
        tmdbId = 100,
        mediaType = "movie",
        title = "Film",
        originalTitle = "Film",
        positionMs = positionMs,
        durationMs = 6_000_000L,
        progressPercent = progressPercent
    )

    private fun tvHistory(
        season: Int = 1,
        episode: Int = 1,
        positionMs: Long = 120_000L,
        progressPercent: Int = 50
    ) = WatchHistoryEntity(
        mediaKey = "tv:200",
        tmdbId = 200,
        mediaType = "tv",
        title = "Dexter: Resurrection",
        originalTitle = "Dexter: Resurrection",
        lastSeason = season,
        lastEpisode = episode,
        positionMs = positionMs,
        durationMs = 3_000_000L,
        progressPercent = progressPercent
    )

    @Test
    fun movie_shownWhenUnwatchedAndHiddenAt90OrAboveOrZeroPosition() {
        val shown = ContinueWatchingResolver.resolveItem(movieHistory(progressPercent = 89), emptySet(), null, today)
        assertNotNull(shown)
        assertEquals(89, shown!!.displayProgressPercent)

        assertNull(ContinueWatchingResolver.resolveItem(movieHistory(progressPercent = 90), emptySet(), null, today))
        assertNull(ContinueWatchingResolver.resolveItem(movieHistory(progressPercent = 92), emptySet(), null, today))
        assertNull(ContinueWatchingResolver.resolveItem(movieHistory(progressPercent = 93), emptySet(), null, today))
        assertNull(ContinueWatchingResolver.resolveItem(movieHistory(progressPercent = 100), emptySet(), null, today))
        assertNull(ContinueWatchingResolver.resolveItem(movieHistory(positionMs = 0L, progressPercent = 0), emptySet(), null, today))
    }

    @Test
    fun tv_unfinishedEpisodeShownImmediatelyWithoutAirStatus() {
        val history = tvHistory(season = 1, episode = 3, progressPercent = 42)
        assertFalse(ContinueWatchingResolver.needsAirStatusCheck(history))

        val resolved = ContinueWatchingResolver.resolveItem(history, emptySet(), airStatus = null, todayIso = today)
        assertNotNull(resolved)
        assertEquals(1, resolved!!.displaySeason)
        assertEquals(3, resolved.displayEpisode)
        assertEquals(42, resolved.displayProgressPercent)
    }

    @Test
    fun tv_finishedEpisodeWithNextAiredShowsNextWithZeroProgress() {
        val history = tvHistory(season = 1, episode = 4, progressPercent = 94)
        assertTrue(ContinueWatchingResolver.needsAirStatusCheck(history))

        val air = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-27")
        )
        val resolved = ContinueWatchingResolver.resolveItem(history, emptySet(), air, today)
        assertNotNull(resolved)
        assertEquals(1, resolved!!.displaySeason)
        assertEquals(5, resolved.displayEpisode)
        assertEquals(0, resolved.displayProgressPercent)
    }

    @Test
    fun tv_finishedLastAiredEpisodeOfOngoingShowIsHidden() {
        val history = tvHistory(season = 1, episode = 8, progressPercent = 100)
        val air = TmdbTvAirStatus(
            id = 200,
            status = "Returning Series",
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-21"),
            nextEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-29")
        )
        assertNull(ContinueWatchingResolver.resolveItem(history, emptySet(), air, today))
    }

    @Test
    fun tv_reappearsWhenNextEpisodeToAirReachesToday() {
        val history = tvHistory(season = 1, episode = 8, progressPercent = 100)
        val air = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-21"),
            nextEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-28")
        )
        val resolved = ContinueWatchingResolver.resolveItem(history, emptySet(), air, today)
        assertNotNull(resolved)
        assertEquals(1, resolved!!.displaySeason)
        assertEquals(9, resolved.displayEpisode)
        assertEquals(0, resolved.displayProgressPercent)
    }

    @Test
    fun tv_dexterRewatchVariantA() {
        val watched1To8 = (1..8).map { 1 to it }.toSet()
        val airWith9 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-28")
        )
        val airOnly8 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-21"),
            nextEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-30")
        )

        // Stopped at 50% while re-watching S1E1, even though S1E9 aired -> Variant A keeps S1E1 50%
        val midRewatch = ContinueWatchingResolver.resolveItem(
            history = tvHistory(season = 1, episode = 1, progressPercent = 50),
            watchedEpisodes = watched1To8,
            airStatus = airWith9,
            todayIso = today
        )
        assertNotNull(midRewatch)
        assertEquals(1, midRewatch!!.displaySeason)
        assertEquals(1, midRewatch.displayEpisode)
        assertEquals(50, midRewatch.displayProgressPercent)

        // Finished re-watching S1E1 and S1E9 NOT aired -> stays hidden (does not suggest watched S1E2)
        assertNull(
            ContinueWatchingResolver.resolveItem(
                history = tvHistory(season = 1, episode = 1, progressPercent = 100),
                watchedEpisodes = watched1To8,
                airStatus = airOnly8,
                todayIso = today
            )
        )

        // Finished re-watching S1E1 and S1E9 HAS aired -> jumps to S1E9
        val afterRewatch = ContinueWatchingResolver.resolveItem(
            history = tvHistory(season = 1, episode = 1, progressPercent = 100),
            watchedEpisodes = watched1To8,
            airStatus = airWith9,
            todayIso = today
        )
        assertNotNull(afterRewatch)
        assertEquals(1, afterRewatch!!.displaySeason)
        assertEquals(9, afterRewatch.displayEpisode)
        assertEquals(0, afterRewatch.displayProgressPercent)
    }

    @Test
    fun tv_multiSeasonRolloverRespectsAirDates() {
        val history = tvHistory(season = 1, episode = 8, progressPercent = 100)
        val futureS2 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(
                TmdbSeason(seasonNumber = 1, episodeCount = 8),
                TmdbSeason(seasonNumber = 2, episodeCount = 8, airDate = "2027-05-01")
            ),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-20"),
            nextEpisodeToAir = TmdbEpisode(seasonNumber = 2, episodeNumber = 1, airDate = "2027-05-01")
        )
        assertNull(ContinueWatchingResolver.resolveItem(history, emptySet(), futureS2, today))

        val airedS2 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(
                TmdbSeason(seasonNumber = 1, episodeCount = 8),
                TmdbSeason(seasonNumber = 2, episodeCount = 8, airDate = "2026-12-28")
            ),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 2, episodeNumber = 1, airDate = "2026-12-28")
        )
        val resolved = ContinueWatchingResolver.resolveItem(history, emptySet(), airedS2, today)
        assertNotNull(resolved)
        assertEquals(2, resolved!!.displaySeason)
        assertEquals(1, resolved.displayEpisode)
    }

    @Test
    fun tv_finishedShowHiddenWhenAirStatusUnavailable() {
        val history = tvHistory(season = 1, episode = 5, progressPercent = 100)
        assertNull(ContinueWatchingResolver.resolveItem(history, emptySet(), airStatus = null, todayIso = today))
    }

    @Test
    fun movie_hiddenWhenBelowMinimumWatchThreshold() {
        assertNull(
            ContinueWatchingResolver.resolveItem(
                movieHistory(positionMs = 70_000L, progressPercent = 0).copy(durationMs = 9_000_000L),
                emptySet(),
                null,
                today
            )
        )
        assertNotNull(
            ContinueWatchingResolver.resolveItem(
                movieHistory(positionMs = 120_000L, progressPercent = 1).copy(durationMs = 9_000_000L),
                emptySet(),
                null,
                today
            )
        )

        val shortFilmTooEarly = movieHistory(positionMs = 25_000L, progressPercent = 4).copy(durationMs = 600_000L)
        val shortFilmStarted = shortFilmTooEarly.copy(positionMs = 30_000L, progressPercent = 5)
        assertNull(ContinueWatchingResolver.resolveItem(shortFilmTooEarly, emptySet(), null, today))
        assertNotNull(ContinueWatchingResolver.resolveItem(shortFilmStarted, emptySet(), null, today))
    }

    @Test
    fun tv_briefOpenThresholdAndAutoNextBehavior() {
        // Brand-new show opened for 20s -> hidden, no air check needed
        val briefFirst = tvHistory(season = 1, episode = 1, positionMs = 20_000L, progressPercent = 0)
        assertFalse(ContinueWatchingResolver.needsAirStatusCheck(briefFirst, emptySet()))
        assertNull(ContinueWatchingResolver.resolveItem(briefFirst, emptySet(), null, today))

        // Auto-next into S1E2 at 5s after finishing S1E1 -> shown immediately
        val autoNextS1E2 = tvHistory(season = 1, episode = 2, positionMs = 5_000L, progressPercent = 0)
        val watchedS1E1 = setOf(1 to 1)
        assertFalse(ContinueWatchingResolver.needsAirStatusCheck(autoNextS1E2, watchedS1E1))
        val shownNext = ContinueWatchingResolver.resolveItem(autoNextS1E2, watchedS1E1, null, today)
        assertNotNull(shownNext)
        assertEquals(1, shownNext!!.displaySeason)
        assertEquals(2, shownNext.displayEpisode)

        // Finished show (S1E1..S1E8 watched), brief 15s peek at S1E1
        val watched1To8 = (1..8).map { 1 to it }.toSet()
        val briefPeekS1E1 = tvHistory(season = 1, episode = 1, positionMs = 15_000L, progressPercent = 0)
        assertTrue(ContinueWatchingResolver.needsAirStatusCheck(briefPeekS1E1, watched1To8))

        val airOnly8 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-21"),
            nextEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-30")
        )
        assertNull(ContinueWatchingResolver.resolveItem(briefPeekS1E1, watched1To8, airOnly8, today))

        val airWith9 = TmdbTvAirStatus(
            id = 200,
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 9, airDate = "2026-12-28")
        )
        val shownNewEp = ContinueWatchingResolver.resolveItem(briefPeekS1E1, watched1To8, airWith9, today)
        assertNotNull(shownNewEp)
        assertEquals(1, shownNewEp!!.displaySeason)
        assertEquals(9, shownNewEp.displayEpisode)
        assertEquals(0, shownNewEp.displayProgressPercent)
    }
}
