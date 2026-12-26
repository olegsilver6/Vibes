package com.vibex.vibes.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.vibex.vibes.VibesApp
import com.vibex.vibes.ui.theme.LocalShowRatings
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val LocalIsScrolling = compositionLocalOf<() -> Boolean> { { false } }

internal val CardShape = RoundedCornerShape(10.dp)
internal val PillShape = RoundedCornerShape(50)
private val BadgeShape = RoundedCornerShape(6.dp)
internal val PlaceholderPainter = ColorPainter(VibesColors.ElevatedSurface)
internal val CardScaleSpec = tween<Float>(durationMillis = 110, easing = FastOutSlowInEasing)
private val VerticalScrollAnimationSpec: AnimationSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 280f
)

internal const val SHARED_BACKDROP_WIDTH = 1280
internal const val SHARED_BACKDROP_HEIGHT = 619
internal val SHARED_BACKDROP_H_COLORS = intArrayOf(0xFF000000.toInt(), 0xD6000000.toInt(), 0x28000000, 0x38000000)
internal val SHARED_BACKDROP_H_STOPS = floatArrayOf(0f, 0.40f, 0.80f, 1f)
internal val SHARED_BACKDROP_V_COLORS = intArrayOf(0x88000000.toInt(), 0x00000000, 0xC8000000.toInt(), 0xFF000000.toInt())
internal val SHARED_BACKDROP_V_STOPS = floatArrayOf(0f, 0.38f, 0.76f, 1f)

internal data class CachedBackdrop(
    val mediaKey: String,
    val url: String,
    val bitmap: androidx.compose.ui.graphics.ImageBitmap
)

internal object SharedBackdropCache {
    @Volatile
    private var current: CachedBackdrop? = null

    fun put(mediaKey: String, url: String, bitmap: androidx.compose.ui.graphics.ImageBitmap) {
        current = CachedBackdrop(mediaKey, url, bitmap)
    }

    fun getForMedia(mediaKey: String): CachedBackdrop? =
        current?.takeIf { it.mediaKey == mediaKey }

    fun getForUrl(url: String): CachedBackdrop? =
        current?.takeIf { it.url == url }
}

internal fun bakeVignettedBackdrop(
    src: android.graphics.Bitmap,
    outW: Int,
    outH: Int,
    hColors: IntArray,
    hStops: FloatArray,
    vColors: IntArray,
    vStops: FloatArray
): androidx.compose.ui.graphics.ImageBitmap {
    val out = android.graphics.Bitmap.createBitmap(outW, outH, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val bmpPaint = android.graphics.Paint(
        android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG
    )
    val scale = maxOf(outW.toFloat() / src.width, outH.toFloat() / src.height)
    val scaledW = src.width * scale
    val scaledH = src.height * scale
    val dx = (outW - scaledW) * 0.5f
    val dy = (outH - scaledH) * 0.5f
    canvas.drawBitmap(src, null, android.graphics.RectF(dx, dy, dx + scaledW, dy + scaledH), bmpPaint)

    val gradPaint = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
    gradPaint.shader = android.graphics.LinearGradient(
        0f, 0f, outW.toFloat(), 0f, hColors, hStops, android.graphics.Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), gradPaint)

    gradPaint.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, outH.toFloat(), vColors, vStops, android.graphics.Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), gradPaint)
    out.setHasAlpha(false)
    return out.asImageBitmap()
}

@Composable
fun rememberImdbTitleRating(mediaType: String, tmdbId: Int): Double? {
    val showRatings = LocalShowRatings.current
    if (!showRatings) return null
    val app = LocalContext.current.applicationContext as VibesApp
    val key = remember(mediaType, tmdbId) { "$mediaType:$tmdbId" }
    val cached = remember(key) { app.imdbRatingRepository.cachedRating(key) }
    if (cached != null) return cached
    val isScrolling = LocalIsScrolling.current
    LaunchedEffect(key) {
        delay(180)
        if (isScrolling()) {
            snapshotFlow(isScrolling).first { !it }
        }
        app.imdbRatingRepository.requestTitleRating(mediaType, tmdbId)
    }
    val rating by remember(key) { app.imdbRatingRepository.observeRating(key) }
        .collectAsState(initial = null)
    return rating
}

@Composable
fun ImdbRatingBadge(
    rating: Double,
    modifier: Modifier = Modifier
) {
    if (!LocalShowRatings.current) return
    Row(
        modifier = modifier
            .background(VibesColors.CardBadgeScrim, BadgeShape)
            .padding(horizontal = 5.5.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = "IMDb",
            tint = VibesColors.ImdbYellow,
            modifier = Modifier.size(11.5.dp)
        )
        Text(
            text = FormatUtils.formatRating(rating),
            color = VibesColors.RatingText,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}

internal fun calculateCenteredScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    centerFraction: Float,
    pinToTop: Boolean = false,
    isAtTop: Boolean = false,
    topScrollRemainingPx: Float = containerSize,
    allowVerticalScroll: Boolean = true
): Float {
    if (containerSize <= 0f) return 0f
    if (!allowVerticalScroll) return 0f
    if (pinToTop) {
        if (isAtTop) return 0f
        val remaining = topScrollRemainingPx.coerceIn(0f, containerSize)
        return if (remaining < 1f) 0f else -remaining
    }
    if (size >= containerSize) return offset
    val targetStart = (containerSize * centerFraction) - (size * 0.5f)
    val delta = offset - targetStart
    return if (kotlin.math.abs(delta) < 12f) 0f else delta
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberVerticalBringIntoViewSpec(
    centerFraction: Float = 0.54f,
    shouldPinToTop: () -> Boolean = { false },
    isAtTop: () -> Boolean = { false },
    topScrollRemainingPx: () -> Float = { Float.MAX_VALUE },
    allowVerticalScroll: () -> Boolean = { true }
): BringIntoViewSpec {
    val pinToTopState = rememberUpdatedState(shouldPinToTop)
    val atTopState = rememberUpdatedState(isAtTop)
    val topScrollRemainingState = rememberUpdatedState(topScrollRemainingPx)
    val allowScrollState = rememberUpdatedState(allowVerticalScroll)
    return remember(centerFraction) {
        object : BringIntoViewSpec {
            @Suppress("DEPRECATION")
            override val scrollAnimationSpec: AnimationSpec<Float>
                get() = VerticalScrollAnimationSpec

            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                calculateCenteredScrollDistance(
                    offset = offset,
                    size = size,
                    containerSize = containerSize,
                    centerFraction = centerFraction,
                    pinToTop = pinToTopState.value(),
                    isAtTop = atTopState.value(),
                    topScrollRemainingPx = topScrollRemainingState.value(),
                    allowVerticalScroll = allowScrollState.value()
                )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberHorizontalBringIntoViewSpec(edgePaddingDp: Dp = 48.dp): BringIntoViewSpec {
    val padPx = with(LocalDensity.current) { edgePaddingDp.toPx() }
    return remember(padPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val trailingEdge = offset + size
                val safeStart = padPx
                val safeEnd = (containerSize - padPx).coerceAtLeast(safeStart + size)
                return when {
                    offset >= safeStart && trailingEdge <= safeEnd -> 0f
                    size >= (containerSize - padPx * 2f) -> offset - safeStart
                    offset < safeStart -> offset - safeStart
                    else -> trailingEdge - safeEnd
                }
            }
        }
    }
}

@Composable
fun PosterMediaCard(
    title: String,
    posterUrl: String?,
    rating: Double = 0.0,
    imdbRating: Double? = null,
    year: String = "",
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
    cardWidth: Dp = 142.dp
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(if (focused) 1.04f else 1f, animationSpec = CardScaleSpec)
        }
    }
    val imageRequest = remember(posterUrl) {
        posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(300, 450)
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                val s = scaleAnim?.value ?: 1f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    if (scaleAnim == null) scaleAnim = Animatable(1f)
                    onFocused()
                } else {
                    centerDownReceived = false
                }
            }
            .onKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                        true
                    }
                    KeyEventType.KeyUp -> {
                        val fire = centerDownReceived
                        centerDownReceived = false
                        if (fire) onClick()
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(CardShape)
                .then(
                    if (focused) {
                        Modifier.border(1.25.dp, VibesColors.TextEmphasis, CardShape)
                    } else Modifier
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    placeholder = PlaceholderPainter,
                    error = PlaceholderPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VibesColors.ElevatedSurface)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = VibesColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (imdbRating != null && imdbRating > 0.0) {
                ImdbRatingBadge(
                    rating = imdbRating,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = title,
            color = if (focused) VibesColors.TextEmphasis else VibesColors.TextTertiary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = year.ifBlank { " " },
            color = VibesColors.QuoteBar,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    progressPercent: Int,
    imdbRating: Double? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
    cardWidth: Dp = 248.dp
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(if (focused) 1.035f else 1f, animationSpec = CardScaleSpec)
        }
    }
    val imageRequest = remember(imageUrl) {
        imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(500, 281)
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = modifier
            .width(cardWidth)
            .aspectRatio(16f / 9f)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                val s = scaleAnim?.value ?: 1f
                scaleX = s
                scaleY = s
            }
            .clip(CardShape)
            .then(
                if (imageRequest == null) Modifier.background(VibesColors.ElevatedSurface)
                else Modifier
            )
            .then(
                if (focused) {
                    Modifier.border(1.25.dp, VibesColors.TextEmphasis, CardShape)
                } else Modifier
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    if (scaleAnim == null) scaleAnim = Animatable(1f)
                    onFocused()
                } else {
                    centerDownReceived = false
                    longPressJob?.cancel()
                    longPressJob = null
                    longPressTriggered = false
                }
            }
            .onKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onKeyEvent false
                if (onLongClick != null) {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                longPressTriggered = false
                                longPressJob?.cancel()
                                longPressJob = scope.launch {
                                    delay(android.view.ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L))
                                    longPressTriggered = true
                                    onLongClick()
                                }
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            longPressJob?.cancel()
                            longPressJob = null
                            if (!longPressTriggered) onClick()
                            longPressTriggered = false
                            true
                        }
                        else -> false
                    }
                } else {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val fire = centerDownReceived
                            centerDownReceived = false
                            if (fire) onClick()
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                placeholder = PlaceholderPainter,
                error = PlaceholderPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, VibesColors.CardGradMid, VibesColors.CardGradBottom)
                    )
                    onDrawBehind {
                        drawRect(brush)
                    }
                }
        )
        if (imdbRating != null && imdbRating > 0.0) {
            ImdbRatingBadge(
                rating = imdbRating,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = VibesColors.TextChip,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = title,
                color = VibesColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(VibesColors.TrackBackground, PillShape)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (progressPercent / 100f).coerceIn(0.03f, 1f))
                        .height(2.dp)
                        .background(VibesColors.TextEmphasis, PillShape)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassActionButton(
    text: String,
    primary: Boolean = false,
    destructive: Boolean = false,
    focusedScale: Float = 1.03f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    idleContainerColor: Color? = null,
    leadingContent: (@Composable (Color) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "btnScale"
    )
    val surfaceModifier = when {
        destructive && focused -> Modifier.background(VibesColors.ButtonDangerFocused, PillShape)
        destructive -> Modifier.background(VibesColors.ButtonDangerIdle, PillShape)
        focused -> Modifier.background(VibesColors.FocusSurfacePure, PillShape)
        primary -> Modifier.background(VibesColors.ButtonPrimaryIdle, PillShape)
        idleContainerColor != null -> Modifier.background(idleContainerColor, PillShape)
        else -> Modifier.flatBlurGlass(
            shape = PillShape,
            tint = GlassSurfaceTint,
            fallbackTint = VibesColors.ControlMedium,
            blurRadius = 20.dp
        )
    }
    val fgColor = when {
        destructive && focused -> VibesColors.FocusSurfacePure
        destructive -> VibesColors.ButtonDangerTextIdle
        focused || primary -> VibesColors.Obsidian
        else -> VibesColors.TextEmphasis
    }

    Row(
        modifier = modifier
            .height(38.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .then(surfaceModifier)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    centerDownReceived = false
                    longPressJob?.cancel()
                    longPressJob = null
                    longPressTriggered = false
                }
            }
            .onKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onKeyEvent false
                if (onLongClick != null) {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                longPressTriggered = false
                                longPressJob?.cancel()
                                longPressJob = scope.launch {
                                    delay(android.view.ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L))
                                    longPressTriggered = true
                                    onLongClick()
                                }
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            longPressJob?.cancel()
                            longPressJob = null
                            if (!longPressTriggered) onClick()
                            longPressTriggered = false
                            true
                        }
                        else -> false
                    }
                } else {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val fire = centerDownReceived
                            centerDownReceived = false
                            if (fire) onClick()
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        leadingContent?.invoke(fgColor)
        Text(
            text = text,
            color = fgColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.opticalButtonText()
        )
    }
}
