package com.vibex.vibes.ui.details

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.imdb.ImdbRatingRepository
import com.vibex.vibes.data.tmdb.TmdbCastMember
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.ui.components.CardScaleSpec
import com.vibex.vibes.ui.components.CardShape
import com.vibex.vibes.ui.components.FaceCenterCropTransformation
import com.vibex.vibes.ui.components.FrostedGlassBlurRadius
import com.vibex.vibes.ui.components.FrostedGlassCardTint
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.components.LocalBackdropBlurSource
import com.vibex.vibes.ui.components.VerticalScrollIndicator
import com.vibex.vibes.ui.components.backdropBlurSource
import com.vibex.vibes.ui.components.flatBlurGlass
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.components.isScrollableNow
import com.vibex.vibes.ui.components.rememberBackdropBlurSource
import com.vibex.vibes.ui.components.ImdbRatingBadge
import com.vibex.vibes.ui.components.LaunchOverlay
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.PlaceholderPainter
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.SHARED_BACKDROP_HEIGHT
import com.vibex.vibes.ui.components.SHARED_BACKDROP_H_COLORS
import com.vibex.vibes.ui.components.SHARED_BACKDROP_H_STOPS
import com.vibex.vibes.ui.components.SHARED_BACKDROP_V_COLORS
import com.vibex.vibes.ui.components.SHARED_BACKDROP_V_STOPS
import com.vibex.vibes.ui.components.SHARED_BACKDROP_WIDTH
import com.vibex.vibes.ui.components.SharedBackdropCache
import com.vibex.vibes.ui.components.bakeVignettedBackdrop
import com.vibex.vibes.ui.components.rememberHorizontalBringIntoViewSpec
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberVerticalBringIntoViewSpec
import com.vibex.vibes.ui.theme.LocalShowRatings
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.VibesFontFamily
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SeasonTabScaleSpec = tween<Float>(durationMillis = 100, easing = FastOutSlowInEasing)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(
    mediaType: String,
    tmdbId: Int,
    autoLaunch: Boolean,
    initialSeason: Int,
    initialEpisode: Int,
    initialOpenPicker: Boolean = false,
    openPickerAfterError: Boolean = false,
    openPickerSeason: Int = 0,
    openPickerEpisode: Int = 0,
    onConsumeOpenPickerAfterError: () -> Unit = {},
    navFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onBack: () -> Unit,
    onOpenDetails: (String, Int) -> Unit,
    onLaunchPlayer: (PlaybackSession) -> Unit,
    vm: DetailsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val primaryBtnFocus = remember { FocusRequester() }
    val listState = rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 6) })
    val scope = rememberCoroutineScope()
    var focusedOnce by remember(tmdbId) { mutableStateOf(false) }
    var showFullOverview by remember(tmdbId) { mutableStateOf(false) }
    var overviewTruncated by remember(tmdbId) { mutableStateOf(false) }
    var overviewFocused by remember(tmdbId) { mutableStateOf(false) }
    val overviewFocus = remember(tmdbId) { FocusRequester() }
    val scrollState = remember(tmdbId) {
        object {
            var pinToTop = true
            var lastRowId = "header"
            var allowVerticalScroll = true
        }
    }

    DisposableEffect(tmdbId) {
        onRegisterMoveDown {
            scrollState.pinToTop = true
            scrollState.allowVerticalScroll = true
            val isScrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
            if (isScrolled || !runCatching { primaryBtnFocus.requestFocus() }.isSuccess) {
                scope.launch {
                    listState.animateScrollToItem(0)
                    repeat(8) {
                        withFrameNanos { }
                        if (runCatching { primaryBtnFocus.requestFocus() }.isSuccess) return@launch
                    }
                }
            }
            true
        }
        onDispose { onRegisterMoveDown(null) }
    }

    LaunchedEffect(mediaType, tmdbId) {
        vm.load(mediaType, tmdbId, autoLaunch, initialSeason, initialEpisode, initialOpenPicker)
    }

    LaunchedEffect(openPickerAfterError, state.details?.id) {
        if (openPickerAfterError && state.details != null) {
            onConsumeOpenPickerAfterError()
            vm.openPicker(openPickerSeason, openPickerEpisode)
        }
    }

    LaunchedEffect(state.details?.id) {
        if (state.details != null && !focusedOnce && !state.showPicker && !showFullOverview && state.launchState is LaunchState.Idle) {
            focusedOnce = true
            runCatching { primaryBtnFocus.requestFocus() }
        }
    }

    LaunchedEffect(state.launchState) {
        if (state.launchState is LaunchState.Ready) {
            vm.consumeReadySession()?.let(onLaunchPlayer)
        }
    }

    BackHandler(enabled = state.launchState !is LaunchState.Idle) {
        vm.cancelLaunch()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (!state.showPicker && !showFullOverview && state.launchState is LaunchState.Idle &&
                    e.type == KeyEventType.KeyDown &&
                    e.nativeKeyEvent.repeatCount == 0 &&
                    e.key == Key.Escape
                ) {
                    onBack()
                    true
                } else false
            }
    ) {
        val normalizedType = if (mediaType == "tv") "tv" else "movie"
        val mediaKey = "$normalizedType:$tmdbId"
        val d = state.details
        val detailsBlurSource = rememberBackdropBlurSource()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropBlurSource(detailsBlurSource)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scrollFraction = if (listState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (listState.firstVisibleItemScrollOffset.toFloat() / 240f).coerceIn(0f, 1f)
                        }
                        alpha = 1f - scrollFraction * 0.52f
                    }
            ) {
                DetailsBackdropLayer(
                    mediaKey = mediaKey,
                    backdropUrl = d?.backdropPath?.let { vm.imageUrl(it, "w1280") }
                )
            }
        }
        if (state.isLoading || d == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.error != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(text = state.error.orEmpty(), color = VibesColors.TextSecondary, fontSize = 13.sp)
                        GlassActionButton(text = "Назад", onClick = onBack)
                    }
                } else {
                    CircularProgressIndicator(color = VibesColors.TextSecondary, strokeWidth = 1.75.dp, modifier = Modifier.size(26.dp))
                }
            }
            return@Box
        }

        val showRatings = LocalShowRatings.current
        val titleImdb = rememberImdbTitleRating(d.mediaType, d.id)
        val metaLine = remember(d, showRatings, titleImdb) {
            buildList {
                if (showRatings) {
                    if (titleImdb != null && titleImdb > 0.0) {
                        add("IMDb ${FormatUtils.formatRating(titleImdb)}")
                    } else if (d.voteAverage > 0.0) {
                        add(FormatUtils.formatRating(d.voteAverage))
                    }
                }
                if (d.year.isNotBlank()) add(d.year)
                val rt = FormatUtils.formatRuntimeMinutes(d.avgRuntimeMinutes)
                if (rt.isNotEmpty()) add(if (d.isTv) "$rt / серия" else rt)
                if (d.genres.isNotEmpty()) add(d.genres.take(3).joinToString(", ") { it.name })
            }.joinToString("  ·  ")
        }

        val seasons = remember(d) {
            if (d.isTv) d.seasons.filter { it.seasonNumber > 0 && it.episodeCount > 0 }.sortedBy { it.seasonNumber }
            else emptyList()
        }
        val cast = remember(d) { d.credits.cast.take(15) }
        val related = remember(d) {
            (d.recommendations.results + d.similar.results)
                .distinctBy { it.id }
                .filter { it.id != d.id }
                .take(16)
        }
        val hasSeasons = seasons.isNotEmpty()
        val seasonsIndex = if (hasSeasons) 1 else -1
        val castIndex = if (cast.isNotEmpty()) 1 + (if (hasSeasons) 1 else 0) else -1
        val relatedIndex = if (related.isNotEmpty()) 1 + (if (hasSeasons) 1 else 0) + (if (cast.isNotEmpty()) 1 else 0) else -1

        val seasonsFirstFocus = remember(d.id) { FocusRequester() }
        val episodesFirstFocus = remember(d.id) { FocusRequester() }
        val castFirstFocus = remember(d.id) { FocusRequester() }
        val relatedFirstFocus = remember(d.id) { FocusRequester() }

        val seasonsRowState = rememberLazyListState()
        val episodesRowState = rememberLazyListState()
        val castRowState = rememberLazyListState()
        val relatedRowState = rememberLazyListState()

        val focusSection: (FocusRequester, Int, LazyListState?) -> Unit = { target, itemIndex, rowState ->
            scrollState.allowVerticalScroll = true
            if (!runCatching { target.requestFocus() }.isSuccess && itemIndex >= 0) {
                scope.launch {
                    listState.animateScrollToItem(itemIndex)
                    rowState?.scrollToItem(0)
                    repeat(10) {
                        withFrameNanos { }
                        if (runCatching { target.requestFocus() }.isSuccess) return@launch
                    }
                }
            }
        }
        val markFocusedRow: (String) -> Unit = { rowId ->
            if (rowId != scrollState.lastRowId) {
                scrollState.lastRowId = rowId
                scrollState.allowVerticalScroll = true
            }
        }
        val verticalSpec = rememberVerticalBringIntoViewSpec(
            centerFraction = 0.54f,
            shouldPinToTop = { scrollState.pinToTop },
            isAtTop = { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 },
            topScrollRemainingPx = {
                if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    val avgSize = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull()?.size?.takeIf { it > 0 } ?: 320
                    (listState.firstVisibleItemIndex * avgSize + listState.firstVisibleItemScrollOffset).toFloat()
                }
            },
            allowVerticalScroll = { scrollState.allowVerticalScroll }
        )
        val horizontalSpec = rememberHorizontalBringIntoViewSpec(48.dp)
        CompositionLocalProvider(
            LocalBackdropBlurSource provides detailsBlurSource,
            LocalBringIntoViewSpec provides verticalSpec,
            LocalIsScrolling provides { listState.isScrollInProgress }
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) {
                        when (e.key) {
                            Key.DirectionUp, Key.DirectionDown, Key.PageUp, Key.PageDown ->
                                scrollState.allowVerticalScroll = true
                            Key.DirectionLeft, Key.DirectionRight ->
                                scrollState.allowVerticalScroll = false
                            else -> Unit
                        }
                    }
                    false
                },
            contentPadding = PaddingValues(top = 96.dp, bottom = 68.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "header", contentType = "header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.60f)
                            .padding(start = 48.dp, end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val logoUrl = vm.imageUrl(d.bestLogoPath, "w500")
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            if (!logoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = logoUrl,
                                    contentDescription = d.displayTitle,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.BottomStart,
                                    modifier = Modifier
                                        .height(70.dp)
                                        .widthIn(max = 380.dp)
                                )
                            } else {
                                Text(
                                    text = d.displayTitle,
                                    color = VibesColors.TextPrimary,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 35.sp,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Quiet monochrome metadata line — real IMDb rating when available
                        Text(
                            text = metaLine,
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!d.overview.isNullOrBlank()) {
                            var overviewCenterDown by remember(d.id) { mutableStateOf(false) }
                            val textMeasurer = rememberTextMeasurer()
                            val density = LocalDensity.current
                            val overviewStyle = remember {
                                TextStyle(
                                    fontFamily = VibesFontFamily,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val maxWidthPx = constraints.maxWidth
                                val truncatedPrefix = remember(d.overview, maxWidthPx, density) {
                                    if (maxWidthPx <= 0) return@remember null
                                    val full = textMeasurer.measure(
                                        text = d.overview,
                                        style = overviewStyle,
                                        maxLines = 4,
                                        constraints = Constraints(maxWidth = maxWidthPx)
                                    )
                                    if (!full.hasVisualOverflow) return@remember null

                                    val ellipsisPx = textMeasurer.measure("…  ", overviewStyle).size.width
                                    val pillPx = with(density) { 40.sp.toPx() }
                                    val safeRight = (maxWidthPx - ellipsisPx - pillPx - 6f).coerceAtLeast(0f)
                                    val lastLineIdx = (full.lineCount - 1).coerceAtLeast(0)
                                    val lastLineMidY = (full.getLineTop(lastLineIdx) + full.getLineBottom(lastLineIdx)) * 0.5f
                                    var cut = full.getOffsetForPosition(Offset(safeRight, lastLineMidY))
                                        .coerceIn(0, d.overview.length)

                                    val lastSpace = d.overview.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), startIndex = (cut - 1).coerceAtLeast(0))
                                    if (lastSpace > 0 && cut - lastSpace <= 14) {
                                        cut = lastSpace
                                    }

                                    var trimmed = d.overview.substring(0, cut)
                                        .trimEnd(' ', '\n', '\t', ',', '.', ';', ':', '—', '–', '-')
                                    var attempts = 0
                                    while (attempts < 20 && trimmed.length > 1) {
                                        val check = textMeasurer.measure(
                                            text = "$trimmed…  ",
                                            style = overviewStyle,
                                            maxLines = 4,
                                            constraints = Constraints(maxWidth = maxWidthPx)
                                        )
                                        val fits = check.lineCount <= 4 &&
                                            !check.hasVisualOverflow &&
                                            (check.lineCount < 4 || check.getLineRight(3) <= maxWidthPx - pillPx - 4f)
                                        if (fits) break
                                        val nextSpace = trimmed.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
                                        trimmed = if (nextSpace > 0 && trimmed.length - nextSpace <= 16) {
                                            trimmed.substring(0, nextSpace)
                                        } else {
                                            trimmed.dropLast(1)
                                        }.trimEnd(' ', '\n', '\t', ',', '.', ';', ':', '—', '–', '-')
                                        attempts++
                                    }
                                    trimmed
                                }
                                val hasOverflow = truncatedPrefix != null
                                SideEffect {
                                    overviewTruncated = hasOverflow
                                }

                                val annotatedOverview = remember(d.overview, truncatedPrefix) {
                                    if (truncatedPrefix != null) {
                                        buildAnnotatedString {
                                            append(truncatedPrefix)
                                            append("…  ")
                                            appendInlineContent("more_pill", "[Ещё]")
                                        }
                                    } else {
                                        AnnotatedString(d.overview)
                                    }
                                }
                                val inlineContent = remember(overviewFocused) {
                                    mapOf(
                                        "more_pill" to InlineTextContent(
                                            placeholder = Placeholder(
                                                width = 36.sp,
                                                height = 16.sp,
                                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                                            )
                                        ) {
                                            val pillSurface = if (overviewFocused) {
                                                Modifier.background(VibesColors.FocusBorder, PillShape)
                                            } else {
                                                Modifier.flatBlurGlass(
                                                    shape = PillShape,
                                                    tint = GlassSurfaceTint,
                                                    fallbackTint = VibesColors.ControlHighlight,
                                                    blurRadius = 14.dp
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .then(pillSurface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Ещё",
                                                    color = if (overviewFocused) VibesColors.Obsidian else VibesColors.TextEmphasis,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    softWrap = false,
                                                    maxLines = 1,
                                                    modifier = Modifier.opticalButtonText()
                                                )
                                            }
                                        }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (hasOverflow && overviewFocused) {
                                                Modifier.flatBlurGlass(
                                                    shape = RoundedCornerShape(14.dp),
                                                    tint = FrostedGlassCardTint,
                                                    fallbackTint = FrostedGlassCardTint,
                                                    blurRadius = FrostedGlassBlurRadius,
                                                    outsetX = 12.dp,
                                                    outsetY = 8.dp
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .then(
                                            if (hasOverflow) {
                                                Modifier
                                                    .focusRequester(overviewFocus)
                                                    .focusProperties {
                                                        up = navFocusRequester
                                                        down = primaryBtnFocus
                                                    }
                                                    .onFocusChanged {
                                                        overviewFocused = it.isFocused
                                                        if (it.isFocused) {
                                                            scrollState.pinToTop = true
                                                            markFocusedRow("header")
                                                        } else {
                                                            overviewCenterDown = false
                                                        }
                                                    }
                                                    .onKeyEvent { e ->
                                                        val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                                                        if (!isCenter) return@onKeyEvent false
                                                        when (e.type) {
                                                            KeyEventType.KeyDown -> {
                                                                if (e.nativeKeyEvent.repeatCount == 0) overviewCenterDown = true
                                                                true
                                                            }
                                                            KeyEventType.KeyUp -> {
                                                                val fire = overviewCenterDown
                                                                overviewCenterDown = false
                                                                if (fire) showFullOverview = true
                                                                true
                                                            }
                                                            else -> false
                                                        }
                                                    }
                                                    .focusable()
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) { showFullOverview = true }
                                            } else Modifier
                                        )
                                ) {
                                    Text(
                                        text = annotatedOverview,
                                        inlineContent = if (hasOverflow) inlineContent else emptyMap(),
                                        color = if (hasOverflow && overviewFocused) VibesColors.TextPrimary else VibesColors.TextBodySoft,
                                        style = overviewStyle,
                                        maxLines = 4
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    val primaryLabel = remember(d, state.history, state.episodeProgress) {
                        if (d.isTv) {
                            val next = vm.resolveNextEpisode()
                            val h = state.history
                            if (next != null && h != null && h.lastSeason > 0) {
                                "Продолжить S${next.first} E${next.second}"
                            } else {
                                "Смотреть S1 E1"
                            }
                        } else {
                            val prog = state.history?.progressPercent ?: 0
                            if (prog in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) "Продолжить ($prog%)" else "Смотреть"
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 48.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val moveDownFromActionsModifier = Modifier.onKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                when {
                                    hasSeasons -> { focusSection(seasonsFirstFocus, seasonsIndex, seasonsRowState); true }
                                    cast.isNotEmpty() -> { focusSection(castFirstFocus, castIndex, castRowState); true }
                                    related.isNotEmpty() -> { focusSection(relatedFirstFocus, relatedIndex, relatedRowState); true }
                                    else -> false
                                }
                            } else false
                        }
                        GlassActionButton(
                            text = primaryLabel,
                            primary = true,
                            onClick = { vm.playPrimary() },
                            onLongClick = { vm.openPicker() },
                            modifier = Modifier
                                .focusRequester(primaryBtnFocus)
                                .focusProperties { up = if (overviewTruncated) overviewFocus else navFocusRequester }
                                .then(moveDownFromActionsModifier)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        scrollState.pinToTop = true
                                        markFocusedRow("header")
                                    }
                                },
                            leadingContent = { tint ->
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                            }
                        )
                        GlassActionButton(
                            text = if (state.isFavorite) "В избранном" else "В избранное",
                            onClick = { vm.toggleFavorite() },
                            modifier = Modifier
                                .focusProperties { up = if (overviewTruncated) overviewFocus else navFocusRequester }
                                .then(moveDownFromActionsModifier)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        scrollState.pinToTop = true
                                        markFocusedRow("header")
                                    }
                                },
                            leadingContent = { tint ->
                                Icon(
                                    imageVector = if (state.isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }
                }
            }

            if (hasSeasons) {
                item(key = "seasons", contentType = "seasons") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                        LazyRow(
                            state = seasonsRowState,
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(
                                items = seasons,
                                key = { _, it -> it.seasonNumber },
                                contentType = { _, _ -> "season_chip" }
                            ) { sIdx, s ->
                                SeasonTab(
                                    label = "Сезон ${s.seasonNumber}",
                                    selected = state.selectedSeason == s.seasonNumber,
                                    onFocused = {
                                        scrollState.pinToTop = false
                                        markFocusedRow("seasons_tabs")
                                    },
                                    onClick = { vm.loadSeason(s.seasonNumber) },
                                    modifier = if (sIdx == 0) Modifier.focusRequester(seasonsFirstFocus) else Modifier
                                )
                            }
                        }
                        }
                        if (state.isLoadingEpisodes) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = VibesColors.TextSecondary, strokeWidth = 1.75.dp, modifier = Modifier.size(24.dp))
                            }
                        } else {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                            LazyRow(
                                state = episodesRowState,
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(
                                    items = state.episodes,
                                    key = { _, it -> it.id },
                                    contentType = { _, _ -> "episode_card" }
                                ) { epIdx, ep ->
                                    val prog = state.episodeProgress[ep.seasonNumber to ep.episodeNumber]?.progressPercent ?: 0
                                    val app = LocalContext.current.applicationContext as VibesApp
                                    val epKey = remember(d.id, ep.seasonNumber, ep.episodeNumber) {
                                        ImdbRatingRepository.episodeKey(d.id, ep.seasonNumber, ep.episodeNumber)
                                    }
                                    val cachedEpImdb = remember(epKey) { app.imdbRatingRepository.cachedRating(epKey) }
                                    val epImdb = cachedEpImdb ?: remember(epKey) {
                                        app.imdbRatingRepository.observeRating(epKey)
                                    }.collectAsState(initial = null).value
                                    var epMod = Modifier.onKeyEvent { e ->
                                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                            when {
                                                cast.isNotEmpty() -> focusSection(castFirstFocus, castIndex, castRowState)
                                                related.isNotEmpty() -> focusSection(relatedFirstFocus, relatedIndex, relatedRowState)
                                            }
                                            true
                                        } else false
                                    }
                                    if (epIdx == 0) {
                                        epMod = epMod.focusRequester(episodesFirstFocus)
                                    }
                                    EpisodeCard(
                                        episode = ep,
                                        stillUrl = vm.imageUrl(ep.stillPath ?: d.backdropPath, "w500"),
                                        progressPercent = prog,
                                        imdbRating = epImdb,
                                        onFocused = {
                                            scrollState.pinToTop = false
                                            markFocusedRow("episodes")
                                        },
                                        onClick = {
                                            vm.playEpisode(ep.seasonNumber, ep.episodeNumber, ep.name)
                                        },
                                        modifier = epMod
                                    )
                                }
                            }
                            }
                        }
                    }
                }
            }

            if (cast.isNotEmpty()) {
                item(key = "cast", contentType = "cast") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "В ролях",
                            color = VibesColors.TextBodySoft,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 48.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                        LazyRow(
                            state = castRowState,
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(
                                items = cast,
                                key = { _, it -> it.id },
                                contentType = { _, _ -> "cast_card" }
                            ) { idx, actor ->
                                var actorMod = Modifier.onKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                                    when (e.key) {
                                        Key.DirectionDown -> {
                                            if (related.isNotEmpty()) {
                                                focusSection(relatedFirstFocus, relatedIndex, relatedRowState)
                                            }
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            when {
                                                hasSeasons && state.episodes.isNotEmpty() -> focusSection(episodesFirstFocus, seasonsIndex, episodesRowState)
                                                hasSeasons -> focusSection(seasonsFirstFocus, seasonsIndex, seasonsRowState)
                                                else -> focusSection(primaryBtnFocus, 0, null)
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                if (idx == 0) {
                                    actorMod = actorMod.focusRequester(castFirstFocus)
                                }
                                CastMemberCard(
                                    actor = actor,
                                    photoUrl = vm.imageUrl(actor.profilePath, "w185"),
                                    onFocused = {
                                        scrollState.pinToTop = false
                                        markFocusedRow("cast")
                                    },
                                    modifier = actorMod
                                )
                            }
                        }
                        }
                    }
                }
            }

            if (related.isNotEmpty()) {
                item(key = "related", contentType = "related") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Похожее",
                            color = VibesColors.TextBodySoft,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 48.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                        LazyRow(
                            state = relatedRowState,
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(
                                items = related,
                                key = { _, it -> it.id },
                                contentType = { _, _ -> "poster_card" }
                            ) { idx, rel ->
                                val relType = rel.mediaType ?: d.mediaType
                                val relImdb = rememberImdbTitleRating(relType, rel.id)
                                var relMod = Modifier.onKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                                        when {
                                            cast.isNotEmpty() -> focusSection(castFirstFocus, castIndex, castRowState)
                                            hasSeasons && state.episodes.isNotEmpty() -> focusSection(episodesFirstFocus, seasonsIndex, episodesRowState)
                                            hasSeasons -> focusSection(seasonsFirstFocus, seasonsIndex, seasonsRowState)
                                            else -> focusSection(primaryBtnFocus, 0, null)
                                        }
                                        true
                                    } else false
                                }
                                if (idx == 0) {
                                    relMod = relMod.focusRequester(relatedFirstFocus)
                                }
                                PosterMediaCard(
                                    title = rel.displayTitle,
                                    posterUrl = vm.imageUrl(rel.posterPath, "w342"),
                                    rating = rel.voteAverage,
                                    imdbRating = relImdb,
                                    year = rel.year,
                                    onFocused = {
                                        scrollState.pinToTop = false
                                        markFocusedRow("related")
                                    },
                                    onClick = { onOpenDetails(relType, rel.id) },
                                    modifier = relMod
                                )
                            }
                        }
                        }
                    }
                }
            }
        }
        }

        if (state.showPicker) {
            TorrentPickerDialog(
                title = d.displayTitle,
                isLoading = state.isSearchingTorrents,
                results = state.torrents,
                errorMessage = state.pickerError,
                targetEpisodeLabel = state.pickerEpisodeLabel,
                onSelectTorrent = { vm.selectTorrent(it) },
                onDismiss = { vm.closePicker() }
            )
        }

        LaunchOverlay(
            state = state.launchState,
            movieTitle = d.displayTitle,
            onCancel = { vm.cancelLaunch() }
        )

        if (showFullOverview && !d.overview.isNullOrBlank()) {
            OverviewDialog(
                title = d.displayTitle,
                metaLine = metaLine,
                overview = d.overview,
                onDismiss = {
                    showFullOverview = false
                    scope.launch {
                        withFrameNanos { }
                        runCatching { overviewFocus.requestFocus() }
                    }
                }
            )
        }
    }
}

@Composable
private fun OverviewDialog(
    title: String,
    metaLine: String,
    overview: String,
    onDismiss: () -> Unit
) {
    val closeFocus = remember { FocusRequester() }
    val textScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { 96.dp.toPx() }

    FrostedModalOverlay(
        onDismiss = onDismiss,
        initialFocusRequester = closeFocus
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .heightIn(max = 520.dp)
                .padding(horizontal = 32.dp)
                .frostedModalSurface(RoundedCornerShape(20.dp))
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val isRepeat = e.nativeKeyEvent.repeatCount > 0
                    val pageStepPx = (textScroll.viewportSize * 0.8f).coerceAtLeast(scrollStepPx)
                    when (e.key) {
                        Key.DirectionDown -> {
                            if (textScroll.canScrollForward) {
                                scope.launch {
                                    if (isRepeat) textScroll.scrollBy(scrollStepPx)
                                    else textScroll.animateScrollBy(scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.DirectionUp -> {
                            if (textScroll.canScrollBackward) {
                                scope.launch {
                                    if (isRepeat) textScroll.scrollBy(-scrollStepPx)
                                    else textScroll.animateScrollBy(-scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.PageDown, Key.ChannelDown -> {
                            if (textScroll.canScrollForward) {
                                scope.launch { textScroll.animateScrollBy(pageStepPx) }
                                true
                            } else false
                        }
                        Key.PageUp, Key.ChannelUp -> {
                            if (textScroll.canScrollBackward) {
                                scope.launch { textScroll.animateScrollBy(-pageStepPx) }
                                true
                            } else false
                        }
                        else -> false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                color = VibesColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    color = VibesColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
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
                VerticalScrollIndicator(scrollState = textScroll)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (textScroll.isScrollableNow) "▲▼ Прокрутка" else "",
                    color = VibesColors.TextMuted,
                    fontSize = 11.5.sp
                )
                GlassActionButton(
                    text = "Закрыть",
                    primary = true,
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeFocus)
                )
            }
        }
    }
}

@Composable
private fun DetailsBackdropLayer(
    mediaKey: String,
    backdropUrl: String?
) {
    val ctx = LocalContext.current
    val initialCached = remember(mediaKey) { SharedBackdropCache.getForMedia(mediaKey) }
    var bakedBitmap by remember(mediaKey) { mutableStateOf<ImageBitmap?>(initialCached?.bitmap) }
    var displayedUrl by remember(mediaKey) { mutableStateOf<String?>(initialCached?.url) }

    DisposableEffect(mediaKey) {
        onDispose {
            bakedBitmap = null
            displayedUrl = null
        }
    }

    LaunchedEffect(mediaKey, backdropUrl) {
        if (backdropUrl.isNullOrBlank()) return@LaunchedEffect
        if (backdropUrl == displayedUrl && bakedBitmap != null) return@LaunchedEffect
        val cached = SharedBackdropCache.getForUrl(backdropUrl)
        if (cached != null) {
            bakedBitmap = cached.bitmap
            displayedUrl = cached.url
            return@LaunchedEffect
        }
        val req = ImageRequest.Builder(ctx)
            .data(backdropUrl)
            .size(1280, 720)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .allowHardware(false)
            .build()
        val result = ctx.imageLoader.execute(req)
        if (result is SuccessResult) {
            val srcBitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@LaunchedEffect
            val baked = withContext(Dispatchers.Default) {
                bakeVignettedBackdrop(
                    src = srcBitmap,
                    outW = SHARED_BACKDROP_WIDTH,
                    outH = SHARED_BACKDROP_HEIGHT,
                    hColors = SHARED_BACKDROP_H_COLORS,
                    hStops = SHARED_BACKDROP_H_STOPS,
                    vColors = SHARED_BACKDROP_V_COLORS,
                    vStops = SHARED_BACKDROP_V_STOPS
                )
            }
            SharedBackdropCache.put(mediaKey, backdropUrl, baked)
            bakedBitmap = baked
            displayedUrl = backdropUrl
        }
    }

    val bmp = bakedBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
        )
    }
}

@Composable
private fun SeasonTab(
    label: String,
    selected: Boolean,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(if (focused) 1.03f else 1f, animationSpec = SeasonTabScaleSpec)
        }
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextBodySoft
    }
    val surfaceModifier = if (focused) {
        Modifier.background(VibesColors.FocusBorder, PillShape)
    } else {
        Modifier.flatBlurGlass(
            shape = PillShape,
            tint = if (selected) VibesColors.ControlSelected else GlassSurfaceTint,
            fallbackTint = if (selected) VibesColors.ControlSelected else VibesColors.ControlIdleSubtle,
            blurRadius = 18.dp
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleAnim?.value ?: 1f
                scaleX = s
                scaleY = s
            }
            .then(surfaceModifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    if (scaleAnim == null) scaleAnim = Animatable(1f)
                    onFocused()
                }
            }
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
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
private fun EpisodeCard(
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
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(if (focused) 1.035f else 1f, animationSpec = CardScaleSpec)
        }
    }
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
                }
            }
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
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
private fun CastMemberCard(
    actor: TmdbCastMember,
    photoUrl: String?,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(if (focused) 1.07f else 1f, animationSpec = CardScaleSpec)
        }
    }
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
                }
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
