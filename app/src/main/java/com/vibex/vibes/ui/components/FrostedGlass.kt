package com.vibex.vibes.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import kotlin.math.ceil
import kotlin.math.roundToInt

val GlassSurfaceTint = VibesColors.GlassSurface
val GlassDrawerTint = VibesColors.GlassDrawer

// Shared frosted-glass card & modal tokens (matches hovered movie overview card)
val FrostedGlassCardTint = VibesColors.FrostedCardTint
val FrostedGlassModalTint = VibesColors.FrostedModalTint
val FrostedGlassCardFallbackTint = VibesColors.FrostedModalFallback
val FrostedGlassModalScrim = VibesColors.FrostedModalScrim
val FrostedGlassBlurRadius = 22.dp

internal const val FROSTED_REVEAL_DURATION_MS = 180
private const val FROSTED_REVEAL_INITIAL_SCALE = 0.97f
private val FrostedFocusCardShape = RoundedCornerShape(14.dp)

fun supportsNativeBackdropBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

class ModalOverlayEntry(
    val id: Any,
    val content: @Composable () -> Unit
)

/**
 * In-window modal overlay host rendered as a sibling above the main content layer,
 * allowing modals to apply real localized RenderEffect blur against the sharp,
 * darkened screen underneath (Android Dialog windows cannot sample the Activity layer).
 */
class ModalOverlayHost {
    val entries = mutableStateListOf<ModalOverlayEntry>()

    val hasActiveModals: Boolean
        get() = entries.isNotEmpty()

    fun add(entry: ModalOverlayEntry) {
        entries.removeAll { it.id === entry.id }
        entries.add(entry)
    }

    fun remove(id: Any) {
        entries.removeAll { it.id === id }
    }
}

val LocalModalOverlayHost = staticCompositionLocalOf<ModalOverlayHost?> { null }

/**
 * Renders a modal dialog inside the same window over a sharp darkened scrim,
 * with D-pad focus trapped inside and Back/Escape dismissing cleanly.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FrostedModalOverlay(
    onDismiss: () -> Unit,
    initialFocusRequester: FocusRequester? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val host = LocalModalOverlayHost.current
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestContent by rememberUpdatedState(content)
    val latestInitialFocus by rememberUpdatedState(initialFocusRequester)
    val entryId = remember { Any() }

    if (host == null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            FrostedModalFrame(
                onDismiss = latestDismiss,
                initialFocusRequester = latestInitialFocus,
                handleBackKey = false,
                content = latestContent
            )
        }
        return
    }

    DisposableEffect(host, entryId) {
        val entry = ModalOverlayEntry(id = entryId) {
            BackHandler(enabled = true) { latestDismiss() }
            FrostedModalFrame(
                onDismiss = latestDismiss,
                initialFocusRequester = latestInitialFocus,
                handleBackKey = true,
                content = latestContent
            )
        }
        host.add(entry)
        onDispose {
            host.remove(entryId)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FrostedModalFrame(
    onDismiss: () -> Unit,
    initialFocusRequester: FocusRequester?,
    handleBackKey: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val modalContainerFocus = remember { FocusRequester() }
    val revealProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        revealProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = FROSTED_REVEAL_DURATION_MS,
                easing = FastOutSlowInEasing
            )
        )
    }

    LaunchedEffect(initialFocusRequester) {
        repeat(6) {
            withFrameNanos { }
            val target = initialFocusRequester ?: modalContainerFocus
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        runCatching { modalContainerFocus.requestFocus() }
    }

    val keyModifier = if (handleBackKey) {
        Modifier.onPreviewKeyEvent { e ->
            if ((e.key == Key.Back || e.key == Key.Escape) &&
                e.type == KeyEventType.KeyDown &&
                e.nativeKeyEvent.repeatCount == 0
            ) {
                onDismiss()
                true
            } else {
                false
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(modalContainerFocus)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .then(keyModifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = revealProgress.value }
                .background(FrostedGlassModalScrim)
        )
        Box(
            modifier = Modifier.graphicsLayer {
                val t = revealProgress.value
                alpha = t
                val s = FROSTED_REVEAL_INITIAL_SCALE + (1f - FROSTED_REVEAL_INITIAL_SCALE) * t
                scaleX = s
                scaleY = s
            },
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Animated frosted-glass focus highlight drawn behind preview text blocks.
 * Expands beyond parent bounds via [layout] without clipping and skips blur rendering while hidden.
 */
@Composable
fun BoxScope.FrostedFocusHighlight(
    visible: Boolean,
    shape: Shape = FrostedFocusCardShape,
    outsetX: Dp = 12.dp,
    outsetY: Dp = 8.dp
) {
    val alphaAnim by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = FROSTED_REVEAL_DURATION_MS, easing = FastOutSlowInEasing),
        label = "frostedFocusAlpha"
    )
    val scaleAnim by animateFloatAsState(
        targetValue = if (visible) 1f else FROSTED_REVEAL_INITIAL_SCALE,
        animationSpec = tween(durationMillis = FROSTED_REVEAL_DURATION_MS, easing = FastOutSlowInEasing),
        label = "frostedFocusScale"
    )
    if (alphaAnim <= 0.01f) return
    Box(
        modifier = Modifier
            .matchParentSize()
            .layout { measurable, constraints ->
                val padX = outsetX.roundToPx()
                val padY = outsetY.roundToPx()
                val placeable = measurable.measure(
                    Constraints.fixed(
                        width = (constraints.maxWidth + padX * 2).coerceAtLeast(0),
                        height = (constraints.maxHeight + padY * 2).coerceAtLeast(0)
                    )
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(-padX, -padY)
                }
            }
            .graphicsLayer {
                alpha = alphaAnim
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .flatBlurGlass(
                shape = shape,
                tint = FrostedGlassCardTint,
                fallbackTint = FrostedGlassCardTint,
                blurRadius = FrostedGlassBlurRadius,
                outsetX = 0.dp,
                outsetY = 0.dp
            )
    )
}

/**
 * Shared inline "Ещё" pill content for truncated preview text blocks (overview, release notes).
 */
@Composable
fun rememberInlineMorePillContent(
    focused: Boolean,
    id: String = "more_pill",
    label: String = "Ещё"
): Map<String, InlineTextContent> = remember(focused, id, label) {
    mapOf(
        id to InlineTextContent(
            placeholder = Placeholder(
                width = 36.sp,
                height = 18.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            )
        ) {
            val pillColor = if (focused) VibesColors.FocusBorder else VibesColors.ControlHighlight
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pillColor, PillShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis,
                    fontSize = 10.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Medium,
                    softWrap = false,
                    maxLines = 1,
                    modifier = Modifier.opticalButtonText(0.dp)
                )
            }
        }
    )
}

/**
 * Applies the shared frosted-glass modal surface matching the hovered overview card.
 */
@Composable
fun Modifier.frostedModalSurface(
    shape: Shape = RoundedCornerShape(20.dp)
): Modifier = this.flatBlurGlass(
    shape = shape,
    tint = FrostedGlassModalTint,
    fallbackTint = FrostedGlassCardFallbackTint,
    blurRadius = FrostedGlassBlurRadius,
    backdropScrim = FrostedGlassModalScrim,
    staticBackdrop = true
)

/**
 * Captures a sibling background layer drawn BEFORE consumers so flat translucent
 * buttons/bars/modals can diffuse real light from the content underneath them.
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

fun Modifier.backdropBlurSource(
    source: BackdropBlurSource,
    enabled: Boolean = true
): Modifier = this
    .onGloballyPositioned { coords ->
        source.originInRoot = coords.positionInRoot()
    }
    .drawWithContent {
        if (enabled && supportsNativeBackdropBlur() && size.width >= 1f && size.height >= 1f) {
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
    outsetY: Dp = 0.dp,
    backdropScrim: Color = Color.Transparent,
    downscale: Float = 4f,
    staticBackdrop: Boolean = false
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
    var positioned by remember { mutableStateOf(false) }

    if (staticBackdrop && outsetX == 0.dp && outsetY == 0.dp) {
        var cachedBaked by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        val keyState = remember {
            object {
                var bakedW = -1
                var bakedH = -1
                var bakedPosX = Float.NaN
                var bakedPosY = Float.NaN
                var reqW = -1
                var reqH = -1
                var reqPosX = Float.NaN
                var reqPosY = Float.NaN
            }
        }
        var bakeRequestVersion by remember { mutableStateOf(0) }

        DisposableEffect(Unit) {
            onDispose {
                cachedBaked = null
            }
        }

        LaunchedEffect(bakeRequestVersion) {
            if (bakeRequestVersion == 0) return@LaunchedEffect
            val targetW = keyState.reqW
            val targetH = keyState.reqH
            val targetX = keyState.reqPosX
            val targetY = keyState.reqPosY
            if (targetW == keyState.bakedW &&
                targetH == keyState.bakedH &&
                targetX == keyState.bakedPosX &&
                targetY == keyState.bakedPosY
            ) return@LaunchedEffect
            withFrameNanos { }
            val baked = runCatching {
                bakeModalBackdrop(
                    src = pillLayer.toImageBitmap(),
                    scrim = backdropScrim,
                    tint = tint
                )
            }.getOrNull()
            if (baked != null) {
                keyState.bakedW = targetW
                keyState.bakedH = targetH
                keyState.bakedPosX = targetX
                keyState.bakedPosY = targetY
                cachedBaked = baked
            }
        }

        return this
            .onGloballyPositioned { coords ->
                posInRoot = coords.positionInRoot()
                positioned = true
            }
            .drawWithCache {
                val totalSize = size
                val outline = shape.createOutline(totalSize, layoutDirection, this)
                val clipPath = outlineToPath(outline)
                val radiusPx = blurRadius.toPx().coerceAtLeast(1f)
                val scaleFactor = downscale.coerceAtLeast(1f)
                val invScale = 1f / scaleFactor
                val smallW = ceil(totalSize.width * invScale).toInt().coerceAtLeast(1)
                val smallH = ceil(totalSize.height * invScale).toInt().coerceAtLeast(1)
                val scaledRadiusPx = (radiusPx * invScale).coerceAtLeast(1f)
                val blurEffect = BlurEffect(scaledRadiusPx, scaledRadiusPx, TileMode.Clamp)
                val baked = cachedBaked
                val cachedBrush = if (baked != null && totalSize.width >= 1f && totalSize.height >= 1f) {
                    val shader = android.graphics.BitmapShader(
                        baked,
                        android.graphics.Shader.TileMode.CLAMP,
                        android.graphics.Shader.TileMode.CLAMP
                    )
                    val matrix = android.graphics.Matrix()
                    matrix.setScale(
                        totalSize.width / baked.width.toFloat(),
                        totalSize.height / baked.height.toFloat()
                    )
                    shader.setLocalMatrix(matrix)
                    ShaderBrush(shader)
                } else {
                    null
                }

                onDrawBehind {
                    val pos = posInRoot
                    val matchesBaked = keyState.bakedW == smallW &&
                        keyState.bakedH == smallH &&
                        keyState.bakedPosX == pos.x &&
                        keyState.bakedPosY == pos.y
                    if (cachedBrush != null && matchesBaked) {
                        drawOutline(outline = outline, brush = cachedBrush)
                        return@onDrawBehind
                    }
                    if (positioned && smallW > 0 && smallH > 0 && source.layer.size.width > 0 && source.layer.size.height > 0) {
                        recordBlurredBackdrop(
                            drawScope = this,
                            pillLayer = pillLayer,
                            source = source,
                            blurEffect = blurEffect,
                            smallW = smallW,
                            smallH = smallH,
                            invScale = invScale,
                            pos = pos
                        )
                        clipPath(clipPath) {
                            scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero) {
                                drawLayer(pillLayer)
                            }
                        }
                        if (keyState.reqW != smallW ||
                            keyState.reqH != smallH ||
                            keyState.reqPosX != pos.x ||
                            keyState.reqPosY != pos.y
                        ) {
                            keyState.reqW = smallW
                            keyState.reqH = smallH
                            keyState.reqPosX = pos.x
                            keyState.reqPosY = pos.y
                            bakeRequestVersion++
                        }
                    }
                    if (backdropScrim.alpha > 0f) {
                        drawOutline(outline = outline, color = backdropScrim)
                    }
                    drawOutline(outline = outline, color = tint)
                }
            }
    }

    return this
        .onGloballyPositioned { coords ->
            posInRoot = coords.positionInRoot()
            positioned = true
        }
        .drawWithCache {
            val outX = outsetX.toPx()
            val outY = outsetY.toPx()
            val totalSize = Size(size.width + outX * 2f, size.height + outY * 2f)
            val outline = shape.createOutline(totalSize, layoutDirection, this)
            val clipPath = outlineToPath(outline)
            val radiusPx = blurRadius.toPx().coerceAtLeast(1f)
            val scaleFactor = downscale.coerceAtLeast(1f)
            val invScale = 1f / scaleFactor
            val smallW = ceil(totalSize.width * invScale).toInt().coerceAtLeast(1)
            val smallH = ceil(totalSize.height * invScale).toInt().coerceAtLeast(1)
            val scaledRadiusPx = (radiusPx * invScale).coerceAtLeast(1f)
            val blurEffect = BlurEffect(scaledRadiusPx, scaledRadiusPx, TileMode.Clamp)

            onDrawBehind {
                if (positioned && smallW > 0 && smallH > 0 && source.layer.size.width > 0 && source.layer.size.height > 0) {
                    recordBlurredBackdrop(
                        drawScope = this,
                        pillLayer = pillLayer,
                        source = source,
                        blurEffect = blurEffect,
                        smallW = smallW,
                        smallH = smallH,
                        invScale = invScale,
                        pos = posInRoot,
                        outX = outX,
                        outY = outY
                    )
                    translate(left = -outX, top = -outY) {
                        clipPath(clipPath) {
                            scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero) {
                                drawLayer(pillLayer)
                            }
                        }
                    }
                }
                translate(left = -outX, top = -outY) {
                    if (backdropScrim.alpha > 0f) {
                        drawOutline(outline = outline, color = backdropScrim)
                    }
                    drawOutline(outline = outline, color = tint)
                }
            }
        }
}

private fun outlineToPath(outline: Outline): Path = Path().apply {
    when (outline) {
        is Outline.Rectangle -> addRect(outline.rect)
        is Outline.Rounded -> addRoundRect(outline.roundRect)
        is Outline.Generic -> addPath(outline.path)
    }
}

private fun recordBlurredBackdrop(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    pillLayer: GraphicsLayer,
    source: BackdropBlurSource,
    blurEffect: BlurEffect,
    smallW: Int,
    smallH: Int,
    invScale: Float,
    pos: Offset,
    outX: Float = 0f,
    outY: Float = 0f
) {
    pillLayer.renderEffect = blurEffect
    pillLayer.clip = true
    val origin = source.originInRoot
    pillLayer.record(
        density = drawScope,
        layoutDirection = drawScope.layoutDirection,
        size = IntSize(smallW, smallH)
    ) {
        drawRect(color = Color.Black)
        scale(scaleX = invScale, scaleY = invScale, pivot = Offset.Zero) {
            translate(
                left = -(pos.x - outX - origin.x),
                top = -(pos.y - outY - origin.y)
            ) {
                drawLayer(source.layer)
            }
        }
    }
}

private fun bakeModalBackdrop(
    src: ImageBitmap,
    scrim: Color,
    tint: Color
): android.graphics.Bitmap? {
    val hw = src.asAndroidBitmap()
    val out = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: return null
    val canvas = android.graphics.Canvas(out)
    if (scrim.alpha > 0f) {
        canvas.drawColor(scrim.toArgb())
    }
    if (tint.alpha > 0f) {
        canvas.drawColor(tint.toArgb())
    }
    out.setHasAlpha(false)
    return out
}

/**
 * True only after initial layout completes and content actually overflows.
 * Prevents Compose's initial `ScrollState.maxValue == Int.MAX_VALUE` sentinel
 * from triggering Frame-1 scrollbar / padding / height jumps.
 */
val ScrollState.isScrollableNow: Boolean
    get() = maxValue > 0 && maxValue != Int.MAX_VALUE

/**
 * Subtle vertical scroll indicator for scrollable TV modal dialogs.
 * Uses [matchParentSize] so it never forces a wrap-content parent [Box] to expand.
 */
@Composable
fun BoxScope.VerticalScrollIndicator(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
) {
    if (!scrollState.isScrollableNow) return
    val density = LocalDensity.current
    var trackHeightPx by remember { mutableStateOf(0) }
    val minThumbPx = with(density) { 28.dp.toPx() }
    val viewportPx = scrollState.viewportSize.toFloat().coerceAtLeast(1f)
    val totalPx = (viewportPx + scrollState.maxValue.toFloat()).coerceAtLeast(1f)
    val thumbHeightPx = if (trackHeightPx > 0) {
        (trackHeightPx * (viewportPx / totalPx)).coerceIn(minThumbPx, trackHeightPx.toFloat())
    } else {
        minThumbPx
    }
    val progress = (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
    val thumbOffsetPx = ((trackHeightPx - thumbHeightPx) * progress).roundToInt().coerceAtLeast(0)
    val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

    Box(modifier = Modifier.matchParentSize()) {
        Box(
            modifier = modifier
                .align(Alignment.CenterEnd)
                .width(3.dp)
                .fillMaxHeight()
                .onSizeChanged { trackHeightPx = it.height }
                .background(VibesColors.ScrollTrack, RoundedCornerShape(50))
        ) {
            if (trackHeightPx > 0) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(0, thumbOffsetPx) }
                        .fillMaxWidth()
                        .height(thumbHeightDp)
                        .background(VibesColors.ScrollThumb, RoundedCornerShape(50))
                )
            }
        }
    }
}
