package com.vibex.vibes.data.skip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipIntroClientTest {

    @Test
    fun parsesIntroDbSegmentsWithMsAndSec() {
        val raw = """
            {
              "imdb_id":"tt0944947",
              "season":2,
              "episode":6,
              "intro":{"start_sec":6,"end_sec":109,"start_ms":6000,"end_ms":109000},
              "recap":null,
              "outro":{"start_sec":3158,"end_sec":3242,"start_ms":3158000,"end_ms":3242000}
            }
        """.trimIndent()
        val (segs, noIntro) = SkipIntroClient.parseIntroDb(raw)
        assertFalse(noIntro)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_158_000L, 3_242_000L), segs[1])
    }

    @Test
    fun parsesIntroDbNoIntroFlag() {
        val raw = """
            {
              "imdb_id":"tt0903747",
              "intro":null,
              "outro":{"start_ms":3431000,"end_ms":3500000},
              "no_intro":true
            }
        """.trimIndent()
        val (segs, noIntro) = SkipIntroClient.parseIntroDb(raw)
        assertTrue(noIntro)
        assertEquals(1, segs.size)
        assertEquals(SkipSegmentType.OUTRO, segs[0].type)
    }

    @Test
    fun parsesSkipDbFormat() {
        val raw = """
            {
              "segments":{
                "intro":{"start_ms":0,"end_ms":116600},
                "recap":null,
                "outro":{"start_ms":3162000,"end_ms":3242400}
              }
            }
        """.trimIndent()
        val segs = SkipIntroClient.parseSkipDb(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 0L, 116_600L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_162_000L, 3_242_400L), segs[1])
    }

    @Test
    fun parsesIntroHaterArray() {
        val raw = """
            [{"start":6,"end":109,"label":"Intro"},{"start":3158,"end":3242,"label":"Outro"}]
        """.trimIndent()
        val segs = SkipIntroClient.parseIntroHater(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_158_000L, 3_242_000L), segs[1])
    }

    @Test
    fun activeAtRespectsSegmentBoundaries() {
        val intro = SkipSegment(SkipSegmentType.INTRO, 6_000L, 109_000L)
        assertFalse(intro.isActiveAt(5_999L))
        assertTrue(intro.isActiveAt(6_000L))
        assertTrue(intro.isActiveAt(50_000L))
        assertTrue(intro.isActiveAt(107_499L))
        assertFalse(intro.isActiveAt(107_500L))
        assertFalse(intro.isActiveAt(120_000L))
    }

    @Test
    fun parsesTheIntroDbFormatWithNullBounds() {
        val raw = """
            {
              "tmdb_id":1399,
              "type":"tv",
              "season":2,
              "episode":2,
              "intro":[{"start_ms":null,"end_ms":113860}],
              "credits":[{"start_ms":3129780,"end_ms":null}]
            }
        """.trimIndent()
        val segs = SkipIntroClient.parseTheIntroDb(raw)
        assertEquals(2, segs.size)
        assertEquals(SkipSegment(SkipSegmentType.INTRO, 0L, 113_860L), segs[0])
        assertEquals(SkipSegment(SkipSegmentType.OUTRO, 3_129_780L, Long.MAX_VALUE), segs[1])
        assertTrue(segs[1].isActiveAt(3_150_000L))
    }
}
