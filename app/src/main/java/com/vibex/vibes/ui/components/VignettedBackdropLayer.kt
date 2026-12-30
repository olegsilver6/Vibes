package com.vibex.vibes.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal suspend fun loadAndBakeBackdrop(ctx: Context, url: String): ImageBitmap? {
    val req = ImageRequest.Builder(ctx)
        .data(url)
        .size(1280, 720)
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .allowHardware(false)
        .build()
    val result = ctx.imageLoader.execute(req)
    if (result !is SuccessResult) return null
    val srcBitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
    return withContext(Dispatchers.Default) {
        try {
            bakeVignettedBackdrop(
                src = srcBitmap,
                outW = SHARED_BACKDROP_WIDTH,
                outH = SHARED_BACKDROP_HEIGHT,
                hColors = SHARED_BACKDROP_H_COLORS,
                hStops = SHARED_BACKDROP_H_STOPS,
                vColors = SHARED_BACKDROP_V_COLORS,
                vStops = SHARED_BACKDROP_V_STOPS
            )
        } finally {
            if (!srcBitmap.isRecycled) srcBitmap.recycle()
        }
    }
}

@Composable
fun VignettedBackdropLayer(
    mediaKey: String?,
    backdropUrl: String?,
    crossfade: Boolean = false,
    isScrolling: () -> Boolean = { false }
) {
    val ctx = LocalContext.current
    val targetUrl = backdropUrl?.takeIf { it.isNotBlank() }
    val stateKey = if (crossfade) Unit else mediaKey

    val initialCached = remember(stateKey) {
        (if (targetUrl != null) SharedBackdropCache.getForUrl(targetUrl) else null)
            ?: (if (mediaKey != null) SharedBackdropCache.getForMedia(mediaKey) else null)
    }
    var previousBitmap by remember(stateKey) { mutableStateOf<ImageBitmap?>(null) }
    var currentBitmap by remember(stateKey) { mutableStateOf<ImageBitmap?>(initialCached?.bitmap) }
    var displayedUrl by remember(stateKey) { mutableStateOf<String?>(initialCached?.url) }
    val fadeAlpha = remember(stateKey) { Animatable(1f) }

    DisposableEffect(stateKey) {
        onDispose {
            previousBitmap = null
            currentBitmap = null
            displayedUrl = null
        }
    }

    LaunchedEffect(targetUrl, mediaKey, crossfade) {
        if (targetUrl == null) return@LaunchedEffect
        if (targetUrl == displayedUrl && currentBitmap != null) return@LaunchedEffect
        val cached = SharedBackdropCache.getForUrl(targetUrl)
        if (cached != null) {
            currentBitmap = cached.bitmap
            displayedUrl = cached.url
            previousBitmap = null
            if (crossfade) fadeAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        if (crossfade && isScrolling()) {
            snapshotFlow(isScrolling).first { !it }
        }
        val nextBitmap = loadAndBakeBackdrop(ctx, targetUrl) ?: return@LaunchedEffect
        if (mediaKey != null) {
            SharedBackdropCache.put(mediaKey, targetUrl, nextBitmap)
        }
        if (crossfade) {
            if (isScrolling()) {
                snapshotFlow(isScrolling).first { !it }
            }
            if (currentBitmap != null && (fadeAlpha.value >= 0.5f || previousBitmap == null)) {
                previousBitmap = currentBitmap
            }
            currentBitmap = nextBitmap
            displayedUrl = targetUrl
            fadeAlpha.snapTo(0f)
            fadeAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)
            )
            previousBitmap = null
        } else {
            currentBitmap = nextBitmap
            displayedUrl = targetUrl
        }
    }

    val prev = previousBitmap
    val curr = currentBitmap
    if (crossfade) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
        ) {
            if (prev != null) {
                Image(
                    bitmap = prev,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (curr != null) {
                Image(
                    bitmap = curr,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.Low,
                    alpha = fadeAlpha.value,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else if (curr != null) {
        Image(
            bitmap = curr,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
        )
    }
}
