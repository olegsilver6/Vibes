package com.vibex.vibes.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Tracks how many modal dialogs are currently visible so the root content layer
 * applies a real Android 12+ RenderEffect backdrop blur ONLY while a dialog is open.
 */
class BackdropBlurController {
    var activeCount by mutableIntStateOf(0)
        internal set
}

val LocalBackdropBlurController = staticCompositionLocalOf<BackdropBlurController?> { null }

val GlassSurfaceTint = Color(0x4214171F)
val GlassDrawerTint = Color(0xB814171F)

fun supportsNativeBackdropBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

fun modalDialogScrimColor(): Color =
    if (supportsNativeBackdropBlur()) Color(0x3D000000) else Color(0xA6000000)

@Composable
fun RegisterModalBackdropBlur() {
    val controller = LocalBackdropBlurController.current
    DisposableEffect(controller) {
        if (controller != null) {
            controller.activeCount += 1
        }
        onDispose {
            if (controller != null) {
                controller.activeCount = (controller.activeCount - 1).coerceAtLeast(0)
            }
        }
    }
}

/**
 * Captures a sibling background layer drawn BEFORE consumers so flat translucent
 * buttons/bars can diffuse real light from the artwork underneath them.
 */
class BackdropBlurSource(val layer: GraphicsLayer) {
    var originInRoot by mutableStateOf(Offset.Zero)
        internal set
}

val LocalBackdropBlurSource = staticCompositionLocalOf<BackdropBlurSource?> { null }

@Composable
fun rememberBackdropBlurSource(): BackdropBlurSource {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropBlurSource(layer) }
}

fun Modifier.backdropBlurSource(source: BackdropBlurSource): Modifier = this
    .onGloballyPositioned { coords ->
        source.originInRoot = coords.positionInRoot()
    }
    .drawWithContent {
        if (supportsNativeBackdropBlur() && size.width >= 1f && size.height >= 1f) {
            source.layer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(source.layer)
        } else {
            drawContent()
        }
    }

/**
 * Flat, borderless Android 17 Quick Settings–style translucent surface with real
 * localized backdrop blur (zero bevels, zero specular gradients, zero noise grain).
 */
@Composable
fun Modifier.flatBlurGlass(
    shape: Shape,
    tint: Color,
    blurRadius: Dp = 20.dp,
    fallbackTint: Color = tint,
    outsetX: Dp = 0.dp,
    outsetY: Dp = 0.dp
): Modifier {
    val source = LocalBackdropBlurSource.current
    if (source == null || !supportsNativeBackdropBlur()) {
        return if (outsetX > 0.dp || outsetY > 0.dp) {
            this.drawWithCache {
                val outX = outsetX.toPx()
                val outY = outsetY.toPx()
                val totalSize = Size(size.width + outX * 2f, size.height + outY * 2f)
                val outline = shape.createOutline(totalSize, layoutDirection, this)
                onDrawBehind {
                    translate(left = -outX, top = -outY) {
                        drawOutline(outline = outline, color = fallbackTint)
                    }
                }
            }
        } else {
            this.background(fallbackTint, shape)
        }
    }

    val pillLayer = rememberGraphicsLayer()
    var posInRoot by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned { coords ->
            posInRoot = coords.positionInRoot()
        }
        .drawWithCache {
            val outX = outsetX.toPx()
            val outY = outsetY.toPx()
            val totalSize = Size(size.width + outX * 2f, size.height + outY * 2f)
            val outline = shape.createOutline(totalSize, layoutDirection, this)
            val radiusPx = blurRadius.toPx().coerceAtLeast(1f)
            val blurEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
            val intW = totalSize.width.roundToInt()
            val intH = totalSize.height.roundToInt()

            onDrawBehind {
                if (intW > 0 && intH > 0 && source.layer.size.width > 0 && source.layer.size.height > 0) {
                    pillLayer.renderEffect = blurEffect
                    pillLayer.clip = true
                    pillLayer.setOutline(outline)
                    val origin = source.originInRoot
                    val pos = posInRoot
                    pillLayer.record(size = IntSize(intW, intH)) {
                        drawRect(color = Color.Black)
                        translate(
                            left = -(pos.x - outX - origin.x),
                            top = -(pos.y - outY - origin.y)
                        ) {
                            drawLayer(source.layer)
                        }
                    }
                    translate(left = -outX, top = -outY) {
                        drawLayer(pillLayer)
                    }
                }
                translate(left = -outX, top = -outY) {
                    drawOutline(outline = outline, color = tint)
                }
            }
        }
}
