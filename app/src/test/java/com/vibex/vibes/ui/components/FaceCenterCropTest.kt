package com.vibex.vibes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FaceCenterCropTest {

    @Test
    fun computeFaceCropTop_clampsHighAndLowFacesAndCentersMidFace() {
        // 184x276 portrait cropped to 184x184 -> maxTop = 92
        assertEquals(0, computeFaceCropTop(srcHeight = 276, cropSize = 184, eyeMidY = 40f))
        // eyeMidY = 120 -> 120 - 184 * 0.42 = 42.72 -> 43
        assertEquals(43, computeFaceCropTop(srcHeight = 276, cropSize = 184, eyeMidY = 120f))
        // very low face -> clamped to maxTop = 92
        assertEquals(92, computeFaceCropTop(srcHeight = 276, cropSize = 184, eyeMidY = 230f))
    }

    @Test
    fun computeFaceCropTop_usesThirtyPercentFallbackWhenNoFaceDetected() {
        // maxTop = 92 -> 92 * 0.30 = 27.6 -> 28
        assertEquals(28, computeFaceCropTop(srcHeight = 276, cropSize = 184, eyeMidY = null))
        assertEquals(0, computeFaceCropTop(srcHeight = 184, cropSize = 184, eyeMidY = null))
    }
}
