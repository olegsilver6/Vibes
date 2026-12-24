package com.vibex.vibes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class BringIntoViewMathTest {

    @Test
    fun middleRowBelowCenterScrollsDownToCenter() {
        // Container 1080, centerFraction 0.54 -> target center 583.2, size 240 -> targetStart 463.2
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f
        )
        assertEquals(700f - (1080f * 0.54f - 120f), delta, 0.01f)
    }

    @Test
    fun middleRowAboveCenterScrollsUpToCenter() {
        val delta = calculateCenteredScrollDistance(
            offset = 180f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f
        )
        assertEquals(180f - (1080f * 0.54f - 120f), delta, 0.01f)
    }

    @Test
    fun itemWithinDeadzoneReturnsZeroForHorizontalStability() {
        val targetStart = (1080f * 0.54f) - 120f
        assertEquals(0f, calculateCenteredScrollDistance(targetStart + 10.5f, 240f, 1080f, 0.54f), 0f)
        assertEquals(0f, calculateCenteredScrollDistance(targetStart - 10.5f, 240f, 1080f, 0.54f), 0f)
    }

    @Test
    fun heroCtaAboveCenterReturnsNegativeSoLazyColumnClampsToTop() {
        val delta = calculateCenteredScrollDistance(
            offset = 430f,
            size = 76f,
            containerSize = 1080f,
            centerFraction = 0.54f
        )
        assertEquals(true, delta < 0f)
    }

    @Test
    fun oversizedItemAlignsToOffset() {
        val delta = calculateCenteredScrollDistance(
            offset = 120f,
            size = 1200f,
            containerSize = 1080f,
            centerFraction = 0.54f
        )
        assertEquals(120f, delta, 0.001f)
    }

    @Test
    fun pinToTopReturnsZeroWhenAlreadyAtTop() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            pinToTop = true,
            isAtTop = true
        )
        assertEquals(0f, delta, 0f)
    }

    @Test
    fun pinToTopScrollsUpWhenNotAtTop() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            pinToTop = true,
            isAtTop = false
        )
        assertEquals(-1080f, delta, 0f)
    }

    @Test
    fun disallowedVerticalScrollReturnsZero() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            allowVerticalScroll = false
        )
        assertEquals(0f, delta, 0f)
    }

    @Test
    fun pinToTopUsesExactRemainingTopScrollForSmoothDeceleration() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            pinToTop = true,
            isAtTop = false,
            topScrollRemainingPx = 180f
        )
        assertEquals(-180f, delta, 0f)
    }

    @Test
    fun pinToTopClampsLargeRemainingTopScrollToContainerSize() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            pinToTop = true,
            isAtTop = false,
            topScrollRemainingPx = 2500f
        )
        assertEquals(-1080f, delta, 0f)
    }

    @Test
    fun pinToTopReturnsZeroWhenSubpixelRemaining() {
        val delta = calculateCenteredScrollDistance(
            offset = 700f,
            size = 240f,
            containerSize = 1080f,
            centerFraction = 0.54f,
            pinToTop = true,
            isAtTop = false,
            topScrollRemainingPx = 0.5f
        )
        assertEquals(0f, delta, 0f)
    }
}
