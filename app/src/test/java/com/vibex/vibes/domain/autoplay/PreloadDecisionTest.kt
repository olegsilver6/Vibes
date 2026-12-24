package com.vibex.vibes.domain.autoplay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreloadDecisionTest {

    @Test
    fun isPreloadSatisfied_returnsTrueImmediatelyWhenPreloadDisabled() {
        assertTrue(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 0L, preloadSize = 0L))
        assertTrue(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 0L, preloadSize = -1L))
    }

    @Test
    fun isPreloadSatisfied_returnsTrueAtNinetyPercentOrEightMb() {
        assertTrue(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 9L * 1024 * 1024, preloadSize = 10L * 1024 * 1024))
        assertTrue(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 8L * 1024 * 1024, preloadSize = 64L * 1024 * 1024))
    }

    @Test
    fun isPreloadSatisfied_returnsFalseWhileBelowThreshold() {
        assertFalse(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 0L, preloadSize = 16L * 1024 * 1024))
        assertFalse(AutoplayOrchestrator.isPreloadSatisfied(preloadedBytes = 4L * 1024 * 1024, preloadSize = 16L * 1024 * 1024))
    }
}
