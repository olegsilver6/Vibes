package com.vibex.vibes.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailsPrefetchIndexTest {
    @Test
    fun `returns null when no visible items or empty list`() {
        assertNull(resolveNextWarmPrefetchIndex(lastVisibleIndex = null, totalItemsCount = 3))
        assertNull(resolveNextWarmPrefetchIndex(lastVisibleIndex = 0, totalItemsCount = 0))
    }

    @Test
    fun `returns next off-screen index when available`() {
        assertEquals(1, resolveNextWarmPrefetchIndex(lastVisibleIndex = 0, totalItemsCount = 3))
        assertEquals(2, resolveNextWarmPrefetchIndex(lastVisibleIndex = 1, totalItemsCount = 3))
    }

    @Test
    fun `returns null when last item is already visible`() {
        assertNull(resolveNextWarmPrefetchIndex(lastVisibleIndex = 2, totalItemsCount = 3))
        assertNull(resolveNextWarmPrefetchIndex(lastVisibleIndex = 3, totalItemsCount = 3))
    }

    @Test
    fun `prev returns null when empty or at first item`() {
        assertNull(resolvePrevWarmPrefetchIndex(firstVisibleIndex = null, totalItemsCount = 3))
        assertNull(resolvePrevWarmPrefetchIndex(firstVisibleIndex = 0, totalItemsCount = 0))
        assertNull(resolvePrevWarmPrefetchIndex(firstVisibleIndex = 0, totalItemsCount = 3))
    }

    @Test
    fun `prev returns previous off-screen index when scrolled down`() {
        assertEquals(0, resolvePrevWarmPrefetchIndex(firstVisibleIndex = 1, totalItemsCount = 3))
        assertEquals(1, resolvePrevWarmPrefetchIndex(firstVisibleIndex = 2, totalItemsCount = 3))
    }
}
