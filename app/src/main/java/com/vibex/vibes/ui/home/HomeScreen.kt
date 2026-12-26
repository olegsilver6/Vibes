package com.vibex.vibes.ui.home

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.ui.components.ContinueWatchingCard
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.components.LocalBackdropBlurSource
import com.vibex.vibes.ui.components.backdropBlurSource
import com.vibex.vibes.ui.components.flatBlurGlass
import com.vibex.vibes.ui.components.rememberBackdropBlurSource
import com.vibex.vibes.ui.components.LocalIsScrolling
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
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val GenreChipShape = RoundedCornerShape(50)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    mode: String,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onOpenDetails: (String, Int) -> Unit,
    onQuickContinue: (String, Int, Int, Int) -> Unit,
    onOpenPicker: (String, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    vm: HomeViewModel = viewModel()
) {
    val catalog by vm.catalogState.collectAsState()
    val continueItems by vm.continueWatching.collectAsState()
    val firstRowFocusRequester = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }
    val rowFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val rowRequester: (String) -> FocusRequester = { key ->
        rowFocusRequesters.getOrPut(key) { FocusRequester() }
    }
    val prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = 6) }
    val listState = rememberLazyListState(prefetchStrategy = prefetchStrategy)
    val scope = rememberCoroutineScope()
    var initialFocusDone by remember(mode) { mutableStateOf(false) }

    val focusContent: () -> Boolean = {
        val lastKey = vm.lastFocusedKey
        val restored = lastKey != null && runCatching { restoreFocusRequester.requestFocus() }.isSuccess
        if (restored) {
            true
        } else if (runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
            true
        } else {
            val targetCenter = listState.layoutInfo.viewportSize.height * 0.54f
            val visibleRows = listState.layoutInfo.visibleItemsInfo
                .sortedBy { kotlin.math.abs((it.offset + it.size * 0.5f) - targetCenter) }
            var focusedAny = false
            for (info in visibleRows) {
                val key = info.key as? String ?: continue
                val req = rowFocusRequesters[key] ?: continue
                if (runCatching { req.requestFocus() }.isSuccess) {
                    focusedAny = true
                    break
                }
            }
            if (!focusedAny) {
                scope.launch {
                    listState.scrollToItem(0)
                    withFrameNanos { }
                    runCatching { contentFocusRequester.requestFocus() }
                }
            }
            true
        }
    }

    DisposableEffect(Unit) {
        onRegisterMoveDown(focusContent)
        onDispose { onRegisterMoveDown(null) }
    }

    LaunchedEffect(mode) {
        vm.load(mode, 0)
    }

    LaunchedEffect(catalog.isLoading, catalog.rows.size) {
        if (!catalog.isLoading && catalog.rows.isNotEmpty() && !initialFocusDone) {
            initialFocusDone = true
            withFrameNanos { }
            focusContent()
        }
    }

    val heroBlurSource = rememberBackdropBlurSource()
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropBlurSource(heroBlurSource)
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
                HeroBackdropLayer(
                    heroStateFlow = vm.heroState,
                    imageUrl = { p, sz -> vm.imageUrl(p, sz) },
                    isScrolling = { listState.isScrollInProgress }
                )
            }
        }

        if (catalog.isLoading && catalog.rows.isEmpty()) {
            var showSlowHint by remember(mode) { mutableStateOf(false) }
            LaunchedEffect(catalog.isLoading, mode) {
                showSlowHint = false
                if (catalog.isLoading) {
                    delay(5500)
                    showSlowHint = true
                }
            }
            val progressFraction = if (catalog.loadingTotal > 0) {
                (catalog.loadingDone.toFloat() / catalog.loadingTotal).coerceIn(0.12f, 1f)
            } else {
                0.12f
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = VibesColors.TextSecondary,
                        strokeWidth = 1.75.dp,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = catalog.loadingStatus.ifBlank { "Загрузка каталога…" },
                        color = VibesColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                    Box(
                        modifier = Modifier
                            .width(180.dp)
                            .height(2.5.dp)
                            .background(VibesColors.TrackBackground, GenreChipShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressFraction)
                                .background(VibesColors.TextChip, GenreChipShape)
                        )
                    }
                    if (showSlowHint) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "TMDB отвечает медленно — при необходимости можно указать прокси в Настройках → Каталог и сеть",
                            color = VibesColors.TextSubtle,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 420.dp)
                        )
                    }
                }
            }
            return@Box
        }

        if (catalog.error != null && catalog.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(text = catalog.error.orEmpty(), color = VibesColors.TextSecondary, fontSize = 13.5.sp)
                    GlassActionButton(
                        text = "Повторить",
                        primary = true,
                        onClick = { vm.load(mode, catalog.selectedGenreId) },
                        modifier = Modifier.focusRequester(contentFocusRequester)
                    )
                }
            }
            return@Box
        }

        val scrollState = remember {
            object {
                var pinToTop = true
                var lastRowId = "hero"
                var allowVerticalScroll = true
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
        val moveUpToHeroModifier = Modifier.onKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                    scope.launch {
                        listState.animateScrollToItem(0)
                        withFrameNanos { }
                        if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                            runCatching { navFocusRequester.requestFocus() }
                        }
                    }
                }
                true
            } else false
        }
        CompositionLocalProvider(
            LocalBackdropBlurSource provides heroBlurSource,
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
            contentPadding = PaddingValues(top = 96.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "hero", contentType = "hero") {
                HeroInfoSection(
                    heroStateFlow = vm.heroState,
                    ctaFocusRequester = contentFocusRequester,
                    navFocusRequester = navFocusRequester,
                    downFocusRequester = firstRowFocusRequester,
                    onHeroFocused = {
                        scrollState.pinToTop = true
                        vm.lastFocusedKey = null
                        markFocusedRow("hero")
                    },
                    onOpenDetails = onOpenDetails
                )
            }

            if (mode == "movie" || mode == "tv") {
                val genres = if (mode == "movie") TmdbClient.MOVIE_GENRES else TmdbClient.TV_GENRES
                item(key = "genres", contentType = "genres") {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(
                            items = genres,
                            key = { _, g -> g.first },
                            contentType = { _, _ -> "genre_chip" }
                        ) { idx, (gid, name) ->
                            val itemKey = "genre_$gid"
                            var chipMod = moveUpToHeroModifier
                            if (idx == 0) {
                                chipMod = chipMod
                                    .focusRequester(firstRowFocusRequester)
                                    .focusRequester(rowRequester("genres"))
                            }
                            if (vm.lastFocusedKey == itemKey) {
                                chipMod = chipMod.focusRequester(restoreFocusRequester)
                            }
                            GenreChip(
                                label = name,
                                selected = catalog.selectedGenreId == gid,
                                onFocused = {
                                    scrollState.pinToTop = true
                                    vm.lastFocusedKey = itemKey
                                    markFocusedRow("genres")
                                },
                                onClick = { vm.load(mode, gid) },
                                modifier = chipMod
                            )
                        }
                    }
                    }
                }
            }

            if (mode == "home" && continueItems.isNotEmpty()) {
                item(key = "continue", contentType = "continue") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Продолжить просмотр",
                            color = VibesColors.TextBodySoft,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                            modifier = Modifier.padding(horizontal = 48.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(
                                items = continueItems,
                                key = { _, it -> it.mediaKey },
                                contentType = { _, _ -> "continue_card" }
                            ) { idx, entry ->
                                val sub = buildString {
                                    val epCode = FormatUtils.episodeCode(entry.lastSeason, entry.lastEpisode)
                                    if (epCode.isNotEmpty()) append(epCode)
                                    if (entry.progressPercent in 1..99) {
                                        if (isNotEmpty()) append("  ·  ")
                                        append("${entry.progressPercent}%")
                                    }
                                }
                                val imdbRating = rememberImdbTitleRating(entry.mediaType, entry.tmdbId)
                                val itemKey = "continue_${entry.mediaKey}"
                                var cwMod = moveUpToHeroModifier
                                if (idx == 0) {
                                    cwMod = cwMod
                                        .focusRequester(firstRowFocusRequester)
                                        .focusRequester(rowRequester("continue"))
                                }
                                if (vm.lastFocusedKey == itemKey) {
                                    cwMod = cwMod.focusRequester(restoreFocusRequester)
                                }
                                ContinueWatchingCard(
                                    title = entry.title,
                                    subtitle = sub,
                                    imageUrl = vm.imageUrl(entry.backdropPath ?: entry.posterPath, "w500"),
                                    progressPercent = entry.progressPercent,
                                    imdbRating = imdbRating,
                                    onFocused = {
                                        scrollState.pinToTop = true
                                        vm.lastFocusedKey = itemKey
                                        markFocusedRow("continue")
                                        vm.onContinueItemFocused(entry)
                                    },
                                    onClick = {
                                        onQuickContinue(
                                            entry.mediaType,
                                            entry.tmdbId,
                                            entry.lastSeason,
                                            entry.lastEpisode
                                        )
                                    },
                                    onLongClick = {
                                        onOpenPicker(
                                            entry.mediaType,
                                            entry.tmdbId,
                                            entry.lastSeason,
                                            entry.lastEpisode
                                        )
                                    },
                                    modifier = cwMod
                                )
                            }
                        }
                        }
                    }
                }
            }

            itemsIndexed(
                items = catalog.rows,
                key = { _, row -> row.id },
                contentType = { _, _ -> "carousel" }
            ) { rowIdx, row ->
                val isFirstCarousel = rowIdx == 0 && mode == "home" && continueItems.isEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = row.title,
                        color = VibesColors.TextBodySoft,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                        modifier = Modifier.padding(horizontal = 48.dp)
                    )
                    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(
                            items = row.items,
                            key = { _, item -> "${row.id}_${item.mediaKey}" },
                            contentType = { _, _ -> "poster_card" }
                        ) { itemIdx, item ->
                            val imdbRating = rememberImdbTitleRating(item.resolvedMediaType, item.id)
                            val cardKey = "${row.id}_${item.mediaKey}"
                            var cardMod: Modifier = if (isFirstCarousel) moveUpToHeroModifier else Modifier
                            if (isFirstCarousel && itemIdx == 0) {
                                cardMod = cardMod.focusRequester(firstRowFocusRequester)
                            }
                            if (itemIdx == 0) {
                                cardMod = cardMod.focusRequester(rowRequester(row.id))
                            }
                            if (vm.lastFocusedKey == cardKey) {
                                cardMod = cardMod.focusRequester(restoreFocusRequester)
                            }
                            PosterMediaCard(
                                title = item.displayTitle,
                                posterUrl = vm.imageUrl(item.posterPath, "w342"),
                                rating = item.voteAverage,
                                imdbRating = imdbRating,
                                year = item.year,
                                onFocused = {
                                    scrollState.pinToTop = false
                                    vm.lastFocusedKey = cardKey
                                    markFocusedRow(row.id)
                                    vm.onItemFocused(item)
                                },
                                onClick = { onOpenDetails(item.resolvedMediaType, item.id) },
                                modifier = cardMod
                            )
                        }
                    }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun HeroBackdropLayer(
    heroStateFlow: StateFlow<HeroState>,
    imageUrl: (String?, String) -> String?,
    isScrolling: () -> Boolean = { false }
) {
    val heroState by heroStateFlow.collectAsState()
    val mediaKey = heroState.item?.mediaKey
    val targetUrl = imageUrl(heroState.item?.backdropPath, "w1280")?.takeIf { it.isNotBlank() }
    val ctx = LocalContext.current

    val initialCached = remember {
        val k = heroStateFlow.value.item?.mediaKey
        val u = imageUrl(heroStateFlow.value.item?.backdropPath, "w1280")?.takeIf { it.isNotBlank() }
        (if (u != null) SharedBackdropCache.getForUrl(u) else null)
            ?: (if (k != null) SharedBackdropCache.getForMedia(k) else null)
    }
    var previousBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var currentBitmap by remember { mutableStateOf<ImageBitmap?>(initialCached?.bitmap) }
    var displayedUrl by remember { mutableStateOf<String?>(initialCached?.url) }
    val fadeAlpha = remember { Animatable(1f) }

    DisposableEffect(Unit) {
        onDispose {
            previousBitmap = null
            currentBitmap = null
            displayedUrl = null
        }
    }

    LaunchedEffect(targetUrl, mediaKey) {
        if (targetUrl == null || targetUrl == displayedUrl) return@LaunchedEffect
        val cached = SharedBackdropCache.getForUrl(targetUrl)
        if (cached != null) {
            currentBitmap = cached.bitmap
            displayedUrl = cached.url
            previousBitmap = null
            fadeAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        if (isScrolling()) {
            snapshotFlow(isScrolling).first { !it }
        }
        val req = ImageRequest.Builder(ctx)
            .data(targetUrl)
            .size(1280, 720)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .allowHardware(false)
            .build()
        val result = ctx.imageLoader.execute(req)
        if (result is SuccessResult) {
            val srcBitmap = (result.drawable as? BitmapDrawable)?.bitmap
                ?: return@LaunchedEffect
            val nextBitmap = withContext(Dispatchers.Default) {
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
            if (mediaKey != null) {
                SharedBackdropCache.put(mediaKey, targetUrl, nextBitmap)
            }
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
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
    ) {
        val prev = previousBitmap
        val curr = currentBitmap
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
}

@Composable
private fun HeroInfoSection(
    heroStateFlow: StateFlow<HeroState>,
    ctaFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onHeroFocused: () -> Unit,
    onOpenDetails: (String, Int) -> Unit
) {
    val heroState by heroStateFlow.collectAsState()
    val item = heroState.item ?: return

    Column(
        modifier = Modifier
            .fillMaxWidth(0.54f)
            .padding(start = 48.dp, end = 24.dp, top = 14.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            val logoUrl = heroState.logoUrl
            if (!logoUrl.isNullOrBlank()) {
                val ctx = LocalContext.current
                val logoReq = remember(logoUrl) {
                    ImageRequest.Builder(ctx)
                        .data(logoUrl)
                        .crossfade(200)
                        .build()
                }
                AsyncImage(
                    model = logoReq,
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    modifier = Modifier
                        .height(56.dp)
                        .widthIn(max = 320.dp)
                )
            }
        }

        // Quiet monochrome metadata line — real IMDb rating when available
        val showRatings = LocalShowRatings.current
        val heroImdb = rememberImdbTitleRating(item.resolvedMediaType, item.id)
        val metaLine = buildList {
            if (showRatings) {
                if (heroImdb != null && heroImdb > 0.0) {
                    add("IMDb ${FormatUtils.formatRating(heroImdb)}")
                } else if (item.voteAverage > 0.0) {
                    add(FormatUtils.formatRating(item.voteAverage))
                }
            }
            if (item.year.isNotBlank()) add(item.year)
            add(if (item.isTv) "Сериал" else "Фильм")
        }.joinToString("  ·  ")

        Text(
            text = metaLine,
            color = VibesColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp),
            contentAlignment = Alignment.TopStart
        ) {
            if (!item.overview.isNullOrBlank()) {
                Text(
                    text = item.overview,
                    color = VibesColors.TextChip,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        GlassActionButton(
            text = "Подробнее",
            primary = true,
            focusedScale = 1.09f,
            onClick = { onOpenDetails(item.resolvedMediaType, item.id) },
            modifier = Modifier
                .focusRequester(ctaFocusRequester)
                .focusProperties {
                    up = navFocusRequester
                }
                .onFocusChanged { if (it.isFocused) onHeroFocused() }
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                        runCatching { downFocusRequester.requestFocus() }.isSuccess
                    } else if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                        runCatching { navFocusRequester.requestFocus() }.isSuccess
                    } else false
                },
            leadingContent = { tint ->
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
            }
        )
    }
}

@Composable
private fun GenreChip(
    label: String,
    selected: Boolean,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "genreScale"
    )
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextChip
    }
    val surfaceModifier = if (focused) {
        Modifier.background(VibesColors.FocusBorder, GenreChipShape)
    } else {
        Modifier.flatBlurGlass(
            shape = GenreChipShape,
            tint = if (selected) VibesColors.ControlSelected else GlassSurfaceTint,
fallbackTint = if (selected) VibesColors.ControlSelected else VibesColors.ControlIdleSubtle,
            blurRadius = 18.dp
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .then(surfaceModifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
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
