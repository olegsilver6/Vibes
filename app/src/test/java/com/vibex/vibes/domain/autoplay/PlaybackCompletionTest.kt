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

        // 120m movie -> 7% = 504s capped to 360s
        val movie120 = 120 * 60_000L
        assertFalse(PlaybackCompletion.isWatched(movie120 - 380_000L, movie120, null, isTv = false))
        assertTrue(PlaybackCompletion.isWatched(movie120 - 300_000L, movie120, null, isTv = false))
    }

    @Test
    fun clampsUnwatchedPercentTo94() {
        val duration = 3_200_000L
        val outroStart = 3_180_000L // ~99.4%
        assertEquals(94, PlaybackCompletion.effectiveProgressPercent(3_100_000L, duration, outroStart, isTv = true))
    }
}
