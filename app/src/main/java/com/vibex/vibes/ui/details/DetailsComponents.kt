package com.vibex.vibes.ui.details

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.vibex.vibes.data.tmdb.TmdbCastMember
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.ui.components.CardScaleSpec
import com.vibex.vibes.ui.components.CardShape
import com.vibex.vibes.ui.components.FaceCenterCropTransformation
import com.vibex.vibes.ui.components.ImdbRatingBadge
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.PlaceholderPainter
import com.vibex.vibes.ui.components.ScrollableFrostedModal
import com.vibex.vibes.ui.components.VignettedBackdropLayer
import com.vibex.vibes.ui.components.isScrollableNow
import com.vibex.vibes.ui.components.tvClickable
import com.vibex.vibes.ui.components.tvFocusScale
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText

private val SeasonTabScaleSpec = tween<Float>(durationMillis = 100, easing = FastOutSlowInEasing)

@Composable
internal fun OverviewDialog(
    title: String,
    metaLine: String,
    overview: String,
    onDismiss: () -> Unit
) {
    ScrollableFrostedModal(
        title = title,
        subtitle = metaLine,
        maxWidth = 680.dp,
        maxHeight = 520.dp,
        showHeaderDivider = false,
        onDismiss = onDismiss
    ) { textScroll ->
        Text(
            text = overview,
            color = VibesColors.TextEmphasis,
            fontSize = 14.5.sp,
            lineHeight = 23.sp,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(textScroll)
                .padding(end = if (textScroll.isScrollableNow) 14.dp else 0.dp)
        )
    }
}

@Composable
internal fun DetailsBackdropLayer(
    mediaKey: String,
    backdropUrl: String?
) {
    VignettedBackdropLayer(
        mediaKey = mediaKey,
        backdropUrl = backdropUrl,
        crossfade = false
    )
}

@Composable
internal fun SeasonTab(
    label: String,
    selected: Boolean,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextBodySoft
    }
    val surfaceModifier = when {
        focused -> Modifier.background(VibesColors.FocusBorder, PillShape)
        selected -> Modifier.background(VibesColors.ControlSelected, PillShape)
        else -> Modifier.background(VibesColors.ControlIdleSubtle, PillShape)
    }

    Box(
        modifier = modifier
            .tvFocusScale(focused = focused, focusedScale = 1.03f, animationSpec = SeasonTabScaleSpec)
            .then(surfaceModifier)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    if (isFocused) onFocused()
                }
            )
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}

@Composable
internal fun EpisodeCard(
    episode: TmdbEpisode,
    stillUrl: String?,
    progressPercent: Int,
    imdbRating: Double? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val imageRequest = remember(stillUrl) {
        stillUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(500, 281)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = modifier
            .width(228.dp)
            .zIndex(if (focused) 1f else 0f)
            .tvFocusScale(focused = focused, focusedScale = 1.035f, animationSpec = CardScaleSpec)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    if (isFocused) onFocused()
                }
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(CardShape)
                .then(
                    if (imageRequest == null) Modifier.background(VibesColors.ElevatedSurface)
                    else Modifier
                )
                .then(
                    if (focused) Modifier.border(1.25.dp, VibesColors.TextEmphasis, CardShape) else Modifier
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = episode.name,
                    placeholder = PlaceholderPainter,
                    error = PlaceholderPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (imdbRating != null && imdbRating > 0.0) {
                ImdbRatingBadge(
                    rating = imdbRating,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                )
            }
            if (progressPercent >= PlaybackCompletion.WATCHED_PERCENT) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Просмотрено",
                    tint = VibesColors.TextEmphasis,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(16.dp)
                )
            }
            if (progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(VibesColors.BackdropTint)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressPercent / 100f)
                            .height(2.dp)
                            .background(VibesColors.TextEmphasis)
                    )
                }
            }
        }
        Text(
            text = "${episode.episodeNumber}. ${episode.name.ifBlank { "Серия ${episode.episodeNumber}" }}",
            color = if (focused) VibesColors.TextPrimary else VibesColors.TextChip,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = buildList {
            episode.runtime?.takeIf { it > 0 }?.let { add("$it мин") }
            episode.airDate?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("  ·  ")
        if (meta.isNotEmpty()) {
            Text(text = meta, color = VibesColors.TextMuted, fontSize = 10.5.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun CastMemberCard(
    actor: TmdbCastMember,
    photoUrl: String?,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val photoReq = remember(photoUrl) {
        photoUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(184, 276)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .allowHardware(false)
                .transformations(FaceCenterCropTransformation)
                .crossfade(false)
                .build()
        }
    }
    Column(
        modifier = modifier
            .width(96.dp)
            .height(126.dp)
            .zIndex(if (focused) 1f else 0f)
            .tvFocusScale(focused = focused, focusedScale = 1.07f, animationSpec = CardScaleSpec)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .then(
                    if (photoReq == null) Modifier.background(VibesColors.ElevatedSurface)
                    else Modifier
                )
                .then(
                    if (focused) Modifier.border(1.5.dp, VibesColors.TextEmphasis, CircleShape) else Modifier
                )
        ) {
            if (photoReq != null) {
                AsyncImage(
                    model = photoReq,
                    contentDescription = actor.name,
                    placeholder = PlaceholderPainter,
                    error = PlaceholderPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(
            text = actor.name,
            color = if (focused) VibesColors.TextPrimary else VibesColors.TextChip,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!actor.character.isNullOrBlank()) {
            Text(
                text = actor.character,
                color = if (focused) VibesColors.TextSecondary else VibesColors.TextMuted,
                fontSize = 9.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
