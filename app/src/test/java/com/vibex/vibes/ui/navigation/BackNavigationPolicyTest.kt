package com.vibex.vibes.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class BackNavigationPolicyTest {

    @Test
    fun `non-tab screen with previous entry pops previous and resets exit tracker`() {
        val tracker = DoubleBackExitTracker(windowMs = 2_000L)
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 1_000L, tracker))
        assertEquals(BackAction.POP_PREVIOUS, resolveBackAction(false, false, true, 1_500L, tracker))
        // Returning home starts a fresh two-press exit sequence
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 2_000L, tracker))
    }

    @Test
    fun `non-tab screen without previous entry navigates home`() {
        val tracker = DoubleBackExitTracker(windowMs = 2_000L)
        assertEquals(BackAction.GO_HOME, resolveBackAction(false, false, false, 1_000L, tracker))
    }

    @Test
    fun `secondary top-level tab always navigates home even with previous entry`() {
        val tracker = DoubleBackExitTracker(windowMs = 2_000L)
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 1_000L, tracker))
        assertEquals(BackAction.GO_HOME, resolveBackAction(false, true, true, 1_500L, tracker))
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 2_000L, tracker))
    }

    @Test
    fun `home requires two back presses within window to exit`() {
        val tracker = DoubleBackExitTracker(windowMs = 2_000L)
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 1_000L, tracker))
        assertEquals(BackAction.EXIT_APP, resolveBackAction(true, false, false, 3_000L, tracker))
        // Tracker resets after exit trigger
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 3_100L, tracker))
    }

    @Test
    fun `home press after window expires shows hint again`() {
        val tracker = DoubleBackExitTracker(windowMs = 2_000L)
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 1_000L, tracker))
        assertEquals(BackAction.SHOW_EXIT_HINT, resolveBackAction(true, false, false, 3_001L, tracker))
        assertEquals(BackAction.EXIT_APP, resolveBackAction(true, false, false, 4_500L, tracker))
    }
}
