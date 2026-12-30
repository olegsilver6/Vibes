package com.vibex.vibes.domain.autoplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackSessionStoreTest {

    private fun sampleSession(hash: String) = PlaybackSession(
        mediaKey = "movie:1",
        tmdbId = 1,
        mediaType = "movie",
        title = "Sample",
        originalTitle = "Sample",
        posterPath = null,
        backdropPath = null,
        year = "2024",
        rating = 7.5,
        torrentHash = hash,
        torrentTitle = "Sample 1080p",
        torrentLink = "magnet:?xt=urn:btih:$hash",
        torrentDetails = null,
        fileId = 1,
        filePath = "sample.mkv",
        streamUrl = "http://127.0.0.1:9085/stream/sample.mkv?play",
        statUrl = "http://127.0.0.1:9085/stream/sample.mkv?stat",
        externalSubtitles = emptyList(),
        ffprobe = null,
        startPositionMs = 0L
    )

    @Test
    fun setCurrentAndClear_manageActiveSession() {
        val store = PlaybackSessionStore()
        assertNull(store.current())
        assertNull(store.session.value)

        val first = sampleSession("hash1")
        store.set(first)
        assertEquals(first, store.current())
        assertEquals(first, store.session.value)

        val second = sampleSession("hash2")
        store.set(second)
        assertEquals(second, store.current())

        store.clear()
        assertNull(store.current())
        assertNull(store.session.value)
    }
}
