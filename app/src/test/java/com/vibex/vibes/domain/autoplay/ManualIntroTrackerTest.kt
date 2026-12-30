package com.vibex.vibes.domain.autoplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ManualIntroTrackerTest {

    @Test
    fun collapsesMultiSeekBurstIntoSingleCandidateAndSavesFixedStartWhenEarly() {
        val tracker = ManualIntroTracker(burstMergeGapMs = 4_000L, settleDelayMs = 3_500L)
        // Burst: +30, +30, +30, -10 starting at 10s -> final delta 80s
        tracker.onUserSeek(fromPosMs = 10_000L, toPosMs = 40_000L, nowMs = 1_000L)
        tracker.onUserSeek(fromPosMs = 40_000L, toPosMs = 70_000L, nowMs = 2_000L)
        tracker.onUserSeek(fromPosMs = 70_000L, toPosMs = 100_000L, nowMs = 3_000L)
        tracker.onUserSeek(fromPosMs = 100_000L, toPosMs = 90_000L, nowMs = 4_000L)

        // Not settled yet
        assertNull(tracker.pollCandidate(nowMs = 6_000L, isPlaying = true, eligible = true))

        // Settled -> hybrid fixed start preserved because origin 10s <= 30s
        val cand = tracker.pollCandidate(nowMs = 8_000L, isPlaying = true, eligible = true)
        assertNotNull(cand)
        assertEquals(80_000L, cand!!.durationMs)
        assertEquals(10_000L, cand.startMs)
        assertNotNull(ManualIntroPref(cand.durationMs, cand.startMs).toFixedSkipSegmentOrNull())

        // Never prompts twice in same episode
        tracker.onUserSeek(fromPosMs = 15_000L, toPosMs = 95_000L, nowMs = 20_000L)
        assertNull(tracker.pollCandidate(nowMs = 30_000L, isPlaying = true, eligible = true))
    }

    @Test
    fun floatingStartAfter30sSavesDurationOnlyWithoutFixedSegment() {
        val tracker = ManualIntroTracker()
        tracker.onUserSeek(fromPosMs = 120_000L, toPosMs = 205_000L, nowMs = 1_000L)
        val cand = tracker.pollCandidate(nowMs = 5_000L, isPlaying = true, eligible = true)
        assertNotNull(cand)
        assertEquals(85_000L, cand!!.durationMs)
        assertEquals(-1L, cand.startMs)
        assertNull(ManualIntroPref(cand.durationMs, cand.startMs).toFixedSkipSegmentOrNull())
    }

    @Test
    fun strictGuards_ineligibleOrOutOfRangeReturnNull() {
        val tracker = ManualIntroTracker()
        // Ineligible (movie or series with online intro data)
        tracker.onUserSeek(fromPosMs = 5_000L, toPosMs = 85_000L, nowMs = 1_000L)
        assertNull(tracker.pollCandidate(nowMs = 5_000L, isPlaying = true, eligible = false))

        // Beyond 10-minute learning window
        tracker.resetForEpisode()
        tracker.onUserSeek(fromPosMs = 650_000L, toPosMs = 730_000L, nowMs = 1_000L)
        assertNull(tracker.pollCandidate(nowMs = 5_000L, isPlaying = true, eligible = true))

        // Too short (< 20s)
        tracker.resetForEpisode()
        tracker.onUserSeek(fromPosMs = 10_000L, toPosMs = 25_000L, nowMs = 1_000L)
        assertNull(tracker.pollCandidate(nowMs = 5_000L, isPlaying = true, eligible = true))

        // Too long (> 180s)
        tracker.resetForEpisode()
        tracker.onUserSeek(fromPosMs = 10_000L, toPosMs = 220_000L, nowMs = 1_000L)
        assertNull(tracker.pollCandidate(nowMs = 5_000L, isPlaying = true, eligible = true))
    }
}
