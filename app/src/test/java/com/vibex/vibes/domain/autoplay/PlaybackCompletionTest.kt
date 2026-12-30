package com.vibex.vibes.domain.autoplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCompletionTest {

    @Test
    fun usesOutroTimestampWhenAvailableAndSane() {
        val duration = 3_200_000L // ~53m
        val outroStart = 3_100_000L // ~97%

        assertFalse(PlaybackCompletion.isWatched(2_880_000L, duration, outroStart, isTv = true))
        assertEquals(90, PlaybackCompletion.effectiveProgressPercent(2_880_000L, duration, outroStart, isTv = true))

        assertTrue(PlaybackCompletion.isWatched(outroStart - 15_000L, duration, outroStart, isTv = true))
        assertEquals(100, PlaybackCompletion.effectiveProgressPercent(outroStart - 15_000L, duration, outroStart, isTv = true))
    }

    @Test
    fun fallbackWindowWithoutOutro_tvAndMovie() {
        // 22m sitcom -> 6% = 79.2s
        val tv22 = 22 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(tv22 - 90_000L, tv22, null, isTv = true))
        assertTrue(PlaybackCompletion.isWatched(tv22 - 75_000L, tv22, null, isTv = true))

        // 55m drama -> 6% = 198s capped to 150s
        val tv55 = 55 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(tv55 - 160_000L, tv55, null, isTv = true))
        assertTrue(PlaybackCompletion.isWatched(tv55 - 140_000L, tv55, null, isTv = true))

        // 120m movie -> 10% = 720s (12m)
        val movie120 = 120 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(movie120 - 750_000L, movie120, null, isTv = false))
        assertTrue(PlaybackCompletion.isWatched(movie120 - 700_000L, movie120, null, isTv = false))

        // 150m movie -> 10% = 900s capped to 780s (13m)
        val movie150 = 150 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(movie150 - 800_000L, movie150, null, isTv = false))
        assertTrue(PlaybackCompletion.isWatched(movie150 - 750_000L, movie150, null, isTv = false))

        // 180m movie with 15m left (91.6%) -> not watched, clamped to 89%
        val movie180 = 180 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(movie180 - 900_000L, movie180, null, isTv = false))
        assertEquals(89, PlaybackCompletion.effectiveProgressPercent(movie180 - 900_000L, movie180, null, isTv = false))
    }

    @Test
    fun clampsUnwatchedPercentTo93() {
        val duration = 3_200_000L
        val outroStart = 3_180_000L // ~99.4%
        assertEquals(93, PlaybackCompletion.effectiveProgressPercent(3_100_000L, duration, outroStart, isTv = true))
    }

    @Test
    fun minContinueStartMs_capsAtTwoMinutesFivePercentOrOnePercentCeil() {
        val movie120 = 120 * 60_000L
        val tv45 = 45 * 60_000L
        val tv22 = 22 * 60_000L
        val short10 = 10 * 60_000L
        val tenet150 = 150 * 60_000L
        val epic240 = 240 * 60_000L

        assertEquals(120_000L, PlaybackCompletion.minContinueStartMs(movie120))
        assertEquals(120_000L, PlaybackCompletion.minContinueStartMs(tv45))
        assertEquals(66_000L, PlaybackCompletion.minContinueStartMs(tv22))
        assertEquals(30_000L, PlaybackCompletion.minContinueStartMs(short10))
        assertEquals(120_000L, PlaybackCompletion.minContinueStartMs(tenet150))
        assertEquals(144_000L, PlaybackCompletion.minContinueStartMs(epic240))
        assertEquals(120_000L, PlaybackCompletion.minContinueStartMs(0L))

        assertFalse(PlaybackCompletion.hasStartedMeaningfully(119_999L, movie120))
        assertTrue(PlaybackCompletion.hasStartedMeaningfully(120_000L, movie120))
        assertFalse(PlaybackCompletion.hasStartedMeaningfully(29_999L, short10))
        assertTrue(PlaybackCompletion.hasStartedMeaningfully(30_000L, short10))
        assertTrue(
            PlaybackCompletion.effectiveProgressPercent(
                PlaybackCompletion.minContinueStartMs(tenet150),
                tenet150,
                outroStartMs = null,
                isTv = false
            ) >= 1
        )
    }

    @Test
    fun shouldShowInProgressPercent_matchesContinueWatchingRules() {
        val movie136 = 136 * 60_000L
        val tv45 = 45 * 60_000L

        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = false, positionMs = 90_000L, durationMs = movie136, progressPercent = 1))
        assertTrue(PlaybackCompletion.shouldShowInProgressPercent(isTv = false, positionMs = 45 * 60_000L, durationMs = movie136, progressPercent = 33))
        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = false, positionMs = 122 * 60_000L, durationMs = movie136, progressPercent = 90))
        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = false, positionMs = 125 * 60_000L, durationMs = movie136, progressPercent = 92))
        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = false, positionMs = movie136, durationMs = movie136, progressPercent = 100))

        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = true, positionMs = 50_000L, durationMs = tv45, progressPercent = 1))
        assertTrue(PlaybackCompletion.shouldShowInProgressPercent(isTv = true, positionMs = 20 * 60_000L, durationMs = tv45, progressPercent = 44))
        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = true, positionMs = 42 * 60_000L, durationMs = tv45, progressPercent = 94))
        assertFalse(PlaybackCompletion.shouldShowInProgressPercent(isTv = true, positionMs = tv45, durationMs = tv45, progressPercent = 100))
    }
}
