package com.vibex.vibes.data.skip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipSegmentMergerTest {

    private fun provider(
        name: String,
        vararg segments: SkipSegment,
        noIntro: Boolean = false
    ) = SkipProviderResult(
        name = name,
        segments = segments.toList(),
        noIntro = noIntro
    )

    @Test
    fun merge_dropsDurationBlindRecapWhenSkipDbKnowsFileWithoutRecap() {
        val results = listOf(
            provider(
                SkipSegmentMerger.PROVIDER_INTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 95_000L),
                SkipSegment(SkipSegmentType.INTRO, 95_000L, 200_000L)
            ),
            provider(
                SkipSegmentMerger.PROVIDER_SKIPDB,
                SkipSegment(SkipSegmentType.INTRO, 0L, 105_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_100_000L, 3_190_000L)
            ),
            provider(
                SkipSegmentMerger.PROVIDER_THEINTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 96_000L)
            )
        )

        val merged = SkipSegmentMerger.merge(results, durationSec = 3_195)
        assertTrue(merged.none { it.type == SkipSegmentType.RECAP })
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 95_000L, 200_000L), merged.first { it.type == SkipSegmentType.INTRO })
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_100_000L, 3_190_000L), merged.first { it.type == SkipSegmentType.OUTRO })
    }

    @Test
    fun merge_keepsSkipDbRecapWhenMatchedByDuration() {
        val results = listOf(
            provider(
                SkipSegmentMerger.PROVIDER_SKIPDB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 65_000L),
                SkipSegment(SkipSegmentType.INTRO, 65_000L, 175_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_200_000L, 3_280_000L)
            )
        )

        val merged = SkipSegmentMerger.merge(results, durationSec = 3_285)
        assertEquals(SkipSegment(SkipSegmentType.RECAP, 0L, 65_000L), merged.first())
    }

    @Test
    fun merge_keepsRecapOnlyWithTwoProviderConsensusWhenSkipDbEmpty() {
        val corroborated = listOf(
            provider(
                SkipSegmentMerger.PROVIDER_INTRODB,
                SkipSegment(SkipSegmentType.RECAP, 2_000L, 92_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_100_000L, 3_190_000L)
            ),
            provider(SkipSegmentMerger.PROVIDER_SKIPDB),
            provider(
                SkipSegmentMerger.PROVIDER_THEINTRODB,
                SkipSegment(SkipSegmentType.RECAP, 5_000L, 98_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_102_000L, 3_192_000L)
            )
        )
        val mergedOk = SkipSegmentMerger.merge(corroborated, durationSec = 3_195)
        assertEquals(SkipSegment(SkipSegmentType.RECAP, 2_000L, 92_000L), mergedOk.first())

        val singleSource = listOf(
            provider(SkipSegmentMerger.PROVIDER_INTRODB),
            provider(SkipSegmentMerger.PROVIDER_SKIPDB),
            provider(
                SkipSegmentMerger.PROVIDER_THEINTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 95_000L)
            )
        )
        assertTrue(SkipSegmentMerger.merge(singleSource, durationSec = 3_195).none { it.type == SkipSegmentType.RECAP })

        val disagreeingSources = listOf(
            provider(
                SkipSegmentMerger.PROVIDER_INTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 60_000L)
            ),
            provider(SkipSegmentMerger.PROVIDER_SKIPDB),
            provider(
                SkipSegmentMerger.PROVIDER_THEINTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 95_000L)
            )
        )
        assertTrue(SkipSegmentMerger.merge(disagreeingSources, durationSec = 3_195).none { it.type == SkipSegmentType.RECAP })
    }

    @Test
    fun merge_dropsRecapWhenProvidersOutroOverflowsActualFileDuration() {
        // Simulates BluRay rip (3195s) where "Previously on..." (~105s) was trimmed,
        // while both duration-blind providers carry WEB-DL timestamps ending at 3300s.
        val results = listOf(
            provider(
                SkipSegmentMerger.PROVIDER_INTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 105_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_190_000L, 3_300_000L)
            ),
            provider(SkipSegmentMerger.PROVIDER_SKIPDB),
            provider(
                SkipSegmentMerger.PROVIDER_THEINTRODB,
                SkipSegment(SkipSegmentType.RECAP, 0L, 105_000L),
                SkipSegment(SkipSegmentType.OUTRO, 3_190_000L, 3_300_000L)
            )
        )

        val merged = SkipSegmentMerger.merge(results, durationSec = 3_195)
        assertFalse(merged.any { it.type == SkipSegmentType.RECAP })
    }
}
