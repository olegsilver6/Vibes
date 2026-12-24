package com.vibex.vibes.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch

@Composable
fun rememberImdbTitleRating(mediaType: String, tmdbId: Int): Double? {
    val showRatings = LocalShowRatings.current
    val app = LocalContext.current.applicationContext as VibesApp
    val key = "$mediaType:$tmdbId"
    LaunchedEffect(key, showRatings) {
        if (showRatings) {
            delay(150)
            app.imdbRatingRepository.requestTitleRating(mediaType, tmdbId)
        }
    }
    val rating by app.imdbRatingRepository.observeRating(key).collectAsState(initial = null)
    return if (showRatings) rating else null
}

@Composable
fun ImdbRatingBadge(
    rating: Double,
    modifier: Modifier = Modifier
) {
    if (!LocalShowRatings.current) return
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xC2000000))
            .padding(horizontal = 5.5.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = "IMDb",
            tint = Color(0xFFF5C518),
            modifier = Modifier.size(11.5.dp)
        )
        Text(
            text = FormatUtils.formatRating(rating),
            color = Color(0xF5FFFFFF),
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
    allowVerticalScroll: Boolean = true
): Float {
    if (containerSize <= 0f) return 0f
    if (!allowVerticalScroll) return 0f
    if (pinToTop) return if (isAtTop) 0f else -containerSize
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
    allowVerticalScroll: () -> Boolean = { true }
): BringIntoViewSpec {
    val pinToTopState = rememberUpdatedState(shouldPinToTop)
    val atTopState = rememberUpdatedState(isAtTop)
    val allowScrollState = rememberUpdatedState(allowVerticalScroll)
    return remember(centerFraction) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                calculateCenteredScrollDistance(
                    offset = offset,
                    size = size,
                    containerSize = containerSize,
                    centerFraction = centerFraction,
                    pinToTop = pinToTopState.value(),
                    isAtTop = atTopState.value(),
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "posterScale"
    )
    val shape = RoundedCornerShape(10.dp)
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
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused() else centerDownReceived = false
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
                .clip(shape)
                .background(VibesColors.ElevatedSurface)
                .then(
                    if (focused) {
                        Modifier.border(1.25.dp, Color(0xE6FFFFFF), shape)
                    } else Modifier
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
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
            color = if (focused) Color(0xE6FFFFFF) else Color(0x8CFFFFFF),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = year.ifBlank { " " },
            color = Color(0x4DFFFFFF),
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.035f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "cwScale"
    )
    val shape = RoundedCornerShape(10.dp)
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
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(shape)
            .background(VibesColors.ElevatedSurface)
            .then(
                if (focused) {
                    Modifier.border(1.25.dp, Color(0xE6FFFFFF), shape)
                } else Modifier
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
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
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0x40000000), Color(0xE0000000))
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
                    color = Color(0xB3FFFFFF),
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
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x33FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (progressPercent / 100f).coerceIn(0.03f, 1f))
                        .height(2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xE6FFFFFF))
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
    focusedScale: Float = 1.03f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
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
    // ZERO borders on any button — airy frosted glass & pure bright white focus
    val bgColor = when {
        focused -> Color(0xFFFFFFFF)
        primary -> Color(0xA6E0E0E0)
        else -> Color(0x1CFFFFFF)
    }
    val fgColor = when {
        focused || primary -> VibesColors.Obsidian
        else -> Color(0xE6FFFFFF)
    }

    Row(
        modifier = modifier
            .height(38.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(50))
            .background(bgColor)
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
