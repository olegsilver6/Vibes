package com.vibex.vibes.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.media.FaceDetector
import coil.size.Size
import coil.transform.Transformation
import kotlin.math.roundToInt

/**
 * Computes the top Y offset for a square crop inside a vertical portrait so the detected
 * eye midpoint sits at 42% of the crop height (leaving room for both hair and chin).
 */
internal fun computeFaceCropTop(
    srcHeight: Int,
    cropSize: Int,
    eyeMidY: Float?
): Int {
    val maxTop = (srcHeight - cropSize).coerceAtLeast(0)
    if (maxTop == 0) return 0
    return if (eyeMidY != null) {
        (eyeMidY - cropSize * 0.42f).roundToInt().coerceIn(0, maxTop)
    } else {
        (maxTop * 0.30f).roundToInt().coerceIn(0, maxTop)
    }
}

/**
 * Zero-dependency Coil transformation using Android's built-in [FaceDetector]
 * to produce a face-centered square bitmap for circular actor avatars.
 * Cached by Coil so detection runs only once per portrait on a background dispatcher.
 */
object FaceCenterCropTransformation : Transformation {
    override val cacheKey: String = "vibes_face_center_crop_v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val srcW = input.width
        val srcH = input.height
        val cropSize = minOf(srcW, srcH)
        if (cropSize <= 0) return input

        if (srcH <= srcW) {
            val cropLeft = (srcW - cropSize) / 2
            return Bitmap.createBitmap(input, cropLeft, 0, cropSize, cropSize)
        }

        val detectW = srcW and 1.inv() // FaceDetector requires even width
        val eyeMidY: Float? = if (detectW < 2) {
            null
        } else {
            val needsCopy = input.config != Bitmap.Config.RGB_565 || detectW != srcW
            val detectBmp = if (needsCopy) {
                Bitmap.createBitmap(detectW, srcH, Bitmap.Config.RGB_565).also { copy ->
                    Canvas(copy).drawBitmap(input, 0f, 0f, null)
                }
            } else {
                input
            }
            try {
                val faces = arrayOfNulls<FaceDetector.Face>(1)
                val found = runCatching {
                    FaceDetector(detectBmp.width, detectBmp.height, 1).findFaces(detectBmp, faces)
                }.getOrDefault(0)
                val face = if (found > 0) faces[0] else null
                if (face != null && face.confidence() >= 0.3f) {
                    val mid = PointF()
                    face.getMidPoint(mid)
                    mid.y
                } else {
                    null
                }
            } finally {
                if (needsCopy && !detectBmp.isRecycled) {
                    detectBmp.recycle()
                }
            }
        }

        val cropTop = computeFaceCropTop(srcH, cropSize, eyeMidY)
        return Bitmap.createBitmap(input, 0, cropTop, cropSize, cropSize)
    }
}
