package com.vibex.vibes.ui.player

import com.vibex.vibes.domain.autoplay.PlaybackSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStatsPollingTest {

    private fun fakeSession(hash: String, fileId: Int): PlaybackSession = PlaybackSession(
        mediaKey = "movie:1",
        tmdbId = 1,
        mediaType = "movie",
        title = "Test",
        originalTitle = "Test",
        posterPath = null,
        backdropPath = null,
        year = "2024",
        rating = 7.5,
        torrentHash = hash,
        torrentTitle = "Test Release",
        torrentLink = "magnet:?xt=urn:btih:$hash",
        torrentDetails = null,
        fileId = fileId,
        filePath = "ep_$fileId.mkv",
        streamUrl = "http://127.0.0.1:9085/stream/ep_$fileId.mkv?play",
        statUrl = "http://127.0.0.1:9085/stream/ep_$fileId.mkv?stat",
        externalSubtitles = emptyList(),
        ffprobe = null,
        startPositionMs = 0L
    )

    @Test
    fun pollsOnlyWhileSubscribedAndStopsAfterTimeout() = runTest {
        val sessionFlow = MutableStateFlow<PlaybackSession?>(fakeSession("hash1", 1))
        val calls = mutableListOf<String>()

        val state = PlayerViewModel.statsPollingFlow(
            sessionFlow = sessionFlow,
            intervalMs = 2_000L
        ) { cur ->
            calls.add("${cur.torrentHash}:${cur.fileId}")
            TorrentLiveStats(downloadSpeedBytesPerSec = calls.size * 100.0, activePeers = calls.size, totalPeers = 10)
        }.stateIn(
            scope = backgroundScope,
            started = SharingStarted.WhileSubscribed(1_000L),
            initialValue = TorrentLiveStats()
        )

        // No subscriber -> zero polling calls
        advanceTimeBy(6_000L)
        runCurrent()
        assertEquals(0, calls.size)

        // Subscribe -> polls immediately and every 2s
        val collector = launch { state.collect {} }
        runCurrent()
        assertEquals(1, calls.size)
        assertEquals(1, state.value.activePeers)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, calls.size)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(3, calls.size)

        // Unsubscribe -> stops after stopTimeoutMillis
        collector.cancel()
        advanceTimeBy(1_500L)
        runCurrent()
        val countAfterStop = calls.size

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(countAfterStop, calls.size)
    }

    @Test
    fun switchesImmediatelyWhenSessionFileChanges() = runTest {
        val sessionFlow = MutableStateFlow<PlaybackSession?>(fakeSession("hash1", 1))
        val calls = mutableListOf<String>()

        val state = PlayerViewModel.statsPollingFlow(
            sessionFlow = sessionFlow,
            intervalMs = 2_000L
        ) { cur ->
            calls.add("${cur.torrentHash}:${cur.fileId}")
            TorrentLiveStats(activePeers = cur.fileId, totalPeers = 20)
        }.stateIn(
            scope = backgroundScope,
            started = SharingStarted.WhileSubscribed(1_000L),
            initialValue = TorrentLiveStats()
        )

        val collector = launch { state.collect {} }
        runCurrent()
        assertEquals(listOf("hash1:1"), calls)
        assertEquals(1, state.value.activePeers)

        advanceTimeBy(500L)
        sessionFlow.value = fakeSession("hash1", 2)
        runCurrent()
        assertEquals(listOf("hash1:1", "hash1:2"), calls)
        assertEquals(2, state.value.activePeers)

        // Duplicate metadata with same hash/fileId/statUrl should not restart polling
        sessionFlow.value = fakeSession("hash1", 2).copy(title = "Updated Title")
        runCurrent()
        assertEquals(listOf("hash1:1", "hash1:2"), calls)

        collector.cancel()
    }
}
