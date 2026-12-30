package com.vibex.vibes.ui.library

import com.vibex.vibes.data.db.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryHistoryDeleteFocusTest {
    @Test
    fun `returns null when deleting last remaining or empty list`() {
        assertNull(resolvePostDeleteFocusIndex(deletedIndex = 0, previousSize = 0))
        assertNull(resolvePostDeleteFocusIndex(deletedIndex = 0, previousSize = 1))
    }

    @Test
    fun `stays on index zero when deleting first of multiple items`() {
        assertEquals(0, resolvePostDeleteFocusIndex(deletedIndex = 0, previousSize = 3))
        assertEquals(0, resolvePostDeleteFocusIndex(deletedIndex = 0, previousSize = 2))
    }

    @Test
    fun `stays on same index when deleting middle item`() {
        assertEquals(1, resolvePostDeleteFocusIndex(deletedIndex = 1, previousSize = 4))
        assertEquals(2, resolvePostDeleteFocusIndex(deletedIndex = 2, previousSize = 5))
    }

    @Test
    fun `moves to previous index when deleting last item`() {
        assertEquals(1, resolvePostDeleteFocusIndex(deletedIndex = 2, previousSize = 3))
        assertEquals(0, resolvePostDeleteFocusIndex(deletedIndex = 1, previousSize = 2))
    }

    @Test
    fun `clamps out of bounds negative index to zero`() {
        assertEquals(0, resolvePostDeleteFocusIndex(deletedIndex = -3, previousSize = 3))
    }

    @Test
    fun `formatHistoryCardMeta hides percent for watched and brief-open items`() {
        val watchedMovie = WatchHistoryEntity(
            mediaKey = "movie:1",
            tmdbId = 1,
            mediaType = "movie",
            title = "Harry Potter",
            originalTitle = "Harry Potter",
            year = "2011",
            positionMs = 120 * 60_000L,
            durationMs = 130 * 60_000L,
            progressPercent = 92
        )
        assertEquals("2011", formatHistoryCardMeta(watchedMovie))

        val inProgressMovie = watchedMovie.copy(
            year = "2020",
            positionMs = 60 * 60_000L,
            durationMs = 133 * 60_000L,
            progressPercent = 45
        )
        assertEquals("2020  ·  45%", formatHistoryCardMeta(inProgressMovie))

        val briefOpenMovie = watchedMovie.copy(
            year = "1999",
            positionMs = 90_000L,
            durationMs = 136 * 60_000L,
            progressPercent = 1
        )
        assertEquals("1999", formatHistoryCardMeta(briefOpenMovie))

        val watchedTv = WatchHistoryEntity(
            mediaKey = "tv:2",
            tmdbId = 2,
            mediaType = "tv",
            title = "Show",
            originalTitle = "Show",
            year = "2025",
            lastSeason = 1,
            lastEpisode = 8,
            positionMs = 42 * 60_000L,
            durationMs = 45 * 60_000L,
            progressPercent = 94
        )
        assertEquals("Сезон 1, Серия 8", formatHistoryCardMeta(watchedTv))

        val inProgressTv = watchedTv.copy(
            lastEpisode = 3,
            positionMs = 20 * 60_000L,
            progressPercent = 44
        )
        assertEquals("Сезон 1, Серия 3  ·  44%", formatHistoryCardMeta(inProgressTv))
    }
}
