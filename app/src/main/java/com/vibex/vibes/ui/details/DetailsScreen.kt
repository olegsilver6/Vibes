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
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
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
import coil.request.Disposable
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
import com.vibex.vibes.ui.components.FrostedFocusHighlight
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.LocalBackdropBlurSource
import com.vibex.vibes.ui.components.VerticalScrollIndicator
import com.vibex.vibes.ui.components.backdropBlurSource
import com.vibex.vibes.ui.components.findMaxFittingLength
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.components.isScrollableNow
import com.vibex.vibes.ui.components.rememberBackdropBlurSource
import com.vibex.vibes.ui.components.rememberInlineMorePillContent
import com.vibex.vibes.ui.components.snapPrefixToWordBoundary
import com.vibex.vibes.ui.components.LaunchOverlay
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.PlaceholderPainter
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.ScrollableFrostedModal
import com.vibex.vibes.ui.components.VignettedBackdropLayer
import com.vibex.vibes.ui.components.tvClickable
import com.vibex.vibes.ui.components.tvFocusScale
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val POSTER_WARMUP_DELAY_MS = 180L
private const val POSTER_WARMUP_COUNT = 6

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
    val listState = rememberLazyListState(
        prefetchStrategy = remember(tmdbId) { WarmNextRowPrefetchStrategy(nestedPrefetchItemCount = 6) }
    )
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
                .backdropBlurSource(detailsBlurSource, enabled = overviewFocused)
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
        val hasImdb = titleImdb != null && titleImdb > 0.0
        val displayRating = if (hasImdb) titleImdb!! else d.voteAverage
        val metaLine = remember(d) {
            buildList {
                if (d.year.isNotBlank()) add(d.year)
                val rt = FormatUtils.formatRuntimeMinutes(d.avgRuntimeMinutes)
                if (rt.isNotEmpty()) add(if (d.isTv) "$rt / серия" else rt)
                if (d.genres.isNotEmpty()) add(d.genres.take(3).joinToString(", ") { it.name })
            }.joinToString("  ·  ")
        }
        val countryLine = remember(d) {
            FormatUtils.formatCountriesLine(
                d.countryEntries.map { (iso, name) -> FormatUtils.formatCountry(iso, name) }
            )
        }
        val directorLine = remember(d) {
            FormatUtils.formatDirectorLine(
                isTv = d.isTv,
                directors = d.directors,
                creators = d.creators
            )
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
        val context = LocalContext.current
        LaunchedEffect(d.id, related, state.tmdbProxyUrl) {
            if (related.isEmpty()) return@LaunchedEffect
            val disposables = mutableListOf<Disposable>()
            try {
                delay(POSTER_WARMUP_DELAY_MS)
                for (rel in related.take(POSTER_WARMUP_COUNT)) {
                    val url = vm.imageUrl(rel.posterPath, "w342")?.takeIf { it.isNotBlank() } ?: continue
                    val req = ImageRequest.Builder(context)
                        .data(url)
                        .size(300, 450)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .allowHardware(true)
                        .crossfade(false)
                        .build()
                    disposables.add(context.imageLoader.enqueue(req))
                }
                awaitCancellation()
            } finally {
                disposables.forEach { it.dispose() }
            }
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
        val overviewStyle = remember {
            TextStyle(
                fontFamily = VibesFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Normal
            )
        }
        val overviewTruncateCache = remember(d.id, d.overview) { HashMap<Int, String?>(2) }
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

                        // Metadata line (star + rating + year/runtime/genres) and separate country/director lines
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if ((showRatings && displayRating > 0.0) || metaLine.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (showRatings && displayRating > 0.0) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = if (hasImdb) "IMDb" else null,
                                            tint = VibesColors.ImdbYellow,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        val ratedMetaLine = buildString {
                                            if (hasImdb) append("IMDb ")
                                            append(FormatUtils.formatRating(displayRating))
                                            if (metaLine.isNotEmpty()) append("  ·  $metaLine")
                                        }
                                        Text(
                                            text = ratedMetaLine,
                                            color = VibesColors.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        Text(
                                            text = metaLine,
                                            color = VibesColors.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (countryLine.isNotEmpty()) {
                                Text(
                                    text = countryLine,
                                    color = VibesColors.TextTertiary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (directorLine.isNotEmpty()) {
                                Text(
                                    text = directorLine,
                                    color = VibesColors.TextTertiary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!d.overview.isNullOrBlank()) {
                            var overviewCenterDown by remember(d.id) { mutableStateOf(false) }
                            val textMeasurer = rememberTextMeasurer()
                            val density = LocalDensity.current
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val maxWidthPx = constraints.maxWidth
                                val truncatedPrefix = remember(d.overview, maxWidthPx, density) {
                                    if (maxWidthPx <= 0) return@remember null
                                    if (overviewTruncateCache.containsKey(maxWidthPx)) {
                                        return@remember overviewTruncateCache[maxWidthPx]
                                    }
                                    val full = textMeasurer.measure(
                                        text = d.overview,
                                        style = overviewStyle,
                                        maxLines = 4,
                                        constraints = Constraints(maxWidth = maxWidthPx)
                                    )
                                    if (!full.hasVisualOverflow) {
                                        overviewTruncateCache[maxWidthPx] = null
                                        return@remember null
                                    }

                                    val ellipsisPx = textMeasurer.measure("…  ", overviewStyle).size.width
                                    val pillPx = with(density) { 40.sp.toPx() }
                                    val safeRight = (maxWidthPx - ellipsisPx - pillPx - 6f).coerceAtLeast(0f)
                                    val lastLineIdx = (full.lineCount - 1).coerceAtLeast(0)
                                    val lastLineMidY = (full.getLineTop(lastLineIdx) + full.getLineBottom(lastLineIdx)) * 0.5f
                                    val rawCut = full.getOffsetForPosition(Offset(safeRight, lastLineMidY))
                                        .coerceIn(0, d.overview.length)
                                    val snapped = snapPrefixToWordBoundary(d.overview, rawCut, maxBacktrack = 14)
                                    val maxLen = snapped.coerceAtLeast(1)
                                    val fittingLen = findMaxFittingLength(maxLen) { candidateLen ->
                                        val cleanEnd = snapPrefixToWordBoundary(d.overview, candidateLen, maxBacktrack = 0)
                                        val candidate = d.overview.substring(0, cleanEnd)
                                        val check = textMeasurer.measure(
                                            text = "$candidate…  ",
                                            style = overviewStyle,
                                            maxLines = 4,
                                            constraints = Constraints(maxWidth = maxWidthPx)
                                        )
                                        check.lineCount <= 4 &&
                                            !check.hasVisualOverflow &&
                                            (check.lineCount < 4 || check.getLineRight(3) <= maxWidthPx - pillPx - 4f)
                                    }
                                    val finalEnd = snapPrefixToWordBoundary(d.overview, fittingLen, maxBacktrack = 16)
                                    d.overview.substring(0, finalEnd.coerceAtLeast(0)).also {
                                        overviewTruncateCache[maxWidthPx] = it
                                    }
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
                                val inlineContent = rememberInlineMorePillContent(focused = overviewFocused)

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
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
                                    FrostedFocusHighlight(visible = hasOverflow && overviewFocused)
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
                            val target = next ?: (1 to 1)
                            val epLabel = FormatUtils.episodeCode(target.first, target.second)
                            val h = state.history
                            if (next != null && h != null && h.lastSeason > 0) {
                                "Продолжить · $epLabel"
                            } else {
                                "Смотреть · $epLabel"
                            }
                        } else {
                            val h = state.history
                            if (h != null && PlaybackCompletion.shouldShowInProgressPercent(
                                    isTv = false,
                                    positionMs = h.positionMs,
                                    durationMs = h.durationMs,
                                    progressPercent = h.progressPercent
                                )
                            ) {
                                "Продолжить (${h.progressPercent}%)"
                            } else {
                                "Смотреть"
                            }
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
                            idleContainerColor = VibesColors.ControlMedium,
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
                precomputedEntries = state.pickerEntries.takeIf { it.isNotEmpty() },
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
