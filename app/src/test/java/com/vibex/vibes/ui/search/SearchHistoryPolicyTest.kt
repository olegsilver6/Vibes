package com.vibex.vibes.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchHistoryPolicyTest {
    @Test
    fun `blank and whitespace-only queries return null`() {
        assertNull(normalizeSearchQueryForHistory("", minLength = 1))
        assertNull(normalizeSearchQueryForHistory("   \t\n  ", minLength = 1))
        assertNull(normalizeSearchQueryForHistory("   ", minLength = 2))
    }

    @Test
    fun `collapses repeated whitespace and trims edges`() {
        assertEquals(
            "Девчата 1961",
            normalizeSearchQueryForHistory("  Девчата   1961\t ", minLength = 2)
        )
    }

    @Test
    fun `explicit submit allows single-character query`() {
        assertEquals("О", normalizeSearchQueryForHistory(" О ", minLength = 1))
    }

    @Test
    fun `result open requires at least two characters`() {
        assertNull(normalizeSearchQueryForHistory("О", minLength = 2))
        assertNull(normalizeSearchQueryForHistory("  О  ", minLength = 2))
        assertEquals("Оно", normalizeSearchQueryForHistory("Оно", minLength = 2))
        assertEquals("IT", normalizeSearchQueryForHistory(" IT ", minLength = 2))
    }
}
