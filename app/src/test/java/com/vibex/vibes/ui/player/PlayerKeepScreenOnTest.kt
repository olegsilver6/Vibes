package com.vibex.vibes.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerKeepScreenOnTest {

    @Test
    fun keepScreenOn_trueWhenPlaying() {
        assertTrue(
            shouldKeepPlayerScreenOn(
                isPlaying = true,
                isBuffering = false,
                playWhenReady = true,
                hasFallback = false,
                hasTerminalError = false
            )
        )
    }

    @Test
    fun keepScreenOn_trueWhenBufferingAndPlayWhenReady() {
        assertTrue(
            shouldKeepPlayerScreenOn(
                isPlaying = false,
                isBuffering = true,
                playWhenReady = true,
                hasFallback = false,
                hasTerminalError = false
            )
        )
    }

    @Test
    fun keepScreenOn_trueDuringFallbackWithoutTerminalError() {
        assertTrue(
            shouldKeepPlayerScreenOn(
                isPlaying = false,
                isBuffering = false,
                playWhenReady = false,
                hasFallback = true,
                hasTerminalError = false
            )
        )
    }

    @Test
    fun keepScreenOn_falseWhenPaused() {
        assertFalse(
            shouldKeepPlayerScreenOn(
                isPlaying = false,
                isBuffering = false,
                playWhenReady = false,
                hasFallback = false,
                hasTerminalError = false
            )
        )
    }

    @Test
    fun keepScreenOn_falseWhenPausedWhileBuffering() {
        assertFalse(
            shouldKeepPlayerScreenOn(
                isPlaying = false,
                isBuffering = true,
                playWhenReady = false,
                hasFallback = false,
                hasTerminalError = false
            )
        )
    }

    @Test
    fun keepScreenOn_falseOnTerminalError() {
        assertFalse(
            shouldKeepPlayerScreenOn(
                isPlaying = true,
                isBuffering = true,
                playWhenReady = true,
                hasFallback = true,
                hasTerminalError = true
            )
        )
    }

    @Test
    fun keepScreenOn_falseWhenIdleOrEnded() {
        assertFalse(
            shouldKeepPlayerScreenOn(
                isPlaying = false,
                isBuffering = false,
                playWhenReady = true,
                hasFallback = false,
                hasTerminalError = false
            )
        )
    }
}
