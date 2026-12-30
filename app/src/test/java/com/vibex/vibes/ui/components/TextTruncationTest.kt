package com.vibex.vibes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTruncationTest {

    @Test
    fun findMaxFittingLength_returnsUpperBoundInSingleCheckWhenItFits() {
        var probes = 0
        val result = findMaxFittingLength(120) { len ->
            probes++
            len <= 200
        }
        assertEquals(120, result)
        assertEquals(1, probes)
    }

    @Test
    fun findMaxFittingLength_usesBinarySearchLogProbes() {
        var probes = 0
        val result = findMaxFittingLength(500) { len ->
            probes++
            len <= 173
        }
        assertEquals(173, result)
        assertTrue("Expected <= 10 probes, got $probes", probes <= 10)
    }

    @Test
    fun findMaxFittingLength_clampsToOneWhenNothingFits() {
        assertEquals(1, findMaxFittingLength(50) { false })
        assertEquals(0, findMaxFittingLength(0) { true })
    }

    @Test
    fun snapPrefixToWordBoundary_snapsBackAndStripsTrailingPunctuation() {
        val text = "Первое предложение, второе слово"
        assertEquals("Первое предложение", text.substring(0, snapPrefixToWordBoundary(text, 24, maxBacktrack = 16)))

        val longWord = "Супердлинноесловобезпробелов"
        assertEquals(15, snapPrefixToWordBoundary(longWord, 15, maxBacktrack = 10))
    }
}
