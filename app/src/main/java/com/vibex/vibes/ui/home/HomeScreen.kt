package com.vibex.vibes.ui.home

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.ui.components.ContinueWatchingCard
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.rememberHorizontalBringIntoViewSpec
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberVerticalBringIntoViewSpec
import com.vibex.vibes.ui.theme.LocalShowRatings
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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
    val listState = rememberLazyListState()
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibesColors.Obsidian)
    ) {
        HeroBackdropLayer(
            heroStateFlow = vm.heroState,
            imageUrl = { p, sz -> vm.imageUrl(p, sz) }
        )

        if (catalog.isLoading && catalog.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color(0x99FFFFFF),
                        strokeWidth = 1.75.dp,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Загрузка каталога…",
                        color = VibesColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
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
                var lastRowChangeMs = 0L
                var allowVerticalScroll = true
            }
        }
        val markFocusedRow: (String) -> Unit = { rowId ->
            val now = android.os.SystemClock.uptimeMillis()
            if (rowId != scrollState.lastRowId) {
                scrollState.lastRowId = rowId
                scrollState.lastRowChangeMs = now
                scrollState.allowVerticalScroll = true
            } else if (now - scrollState.lastRowChangeMs > 280L) {
                scrollState.allowVerticalScroll = false
            }
        }
        val verticalSpec = rememberVerticalBringIntoViewSpec(
            centerFraction = 0.54f,
            shouldPinToTop = { scrollState.pinToTop },
            isAtTop = { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 },
            allowVerticalScroll = { scrollState.allowVerticalScroll }
        )
        val horizontalSpec = rememberHorizontalBringIntoViewSpec(48.dp)
        val moveUpToHeroModifier = Modifier.onKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                    scope.launch {
                        listState.scrollToItem(0)
                        withFrameNanos { }
                        if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                            runCatching { navFocusRequester.requestFocus() }
                        }
                    }
                }
                true
            } else false
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides verticalSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 96.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "hero") {
                HeroInfoSection(
                    heroStateFlow = vm.heroState,
                    ctaFocusRequester = contentFocusRequester,
                    navFocusRequester = navFocusRequester,
                    downFocusRequester = firstRowFocusRequester,
                    onHeroFocused = {
                        scrollState.pinToTop = true
                        vm.lastFocusedKey = null
                        markFocusedRow("hero")
                        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                    },
                    onOpenDetails = onOpenDetails
                )
            }

            if (mode == "movie" || mode == "tv") {
                val genres = if (mode == "movie") TmdbClient.MOVIE_GENRES else TmdbClient.TV_GENRES
                item(key = "genres") {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(genres, key = { _, g -> g.first }) { idx, (gid, name) ->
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
                item(key = "continue") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Продолжить просмотр",
                            color = Color(0xCCFFFFFF),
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
                            itemsIndexed(continueItems, key = { _, it -> it.mediaKey }) { idx, entry ->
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

            itemsIndexed(catalog.rows, key = { _, row -> row.id }) { rowIdx, row ->
                val isFirstCarousel = rowIdx == 0 && mode == "home" && continueItems.isEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = row.title,
                        color = Color(0xCCFFFFFF),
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
                        itemsIndexed(row.items, key = { _, item -> "${row.id}_${item.mediaKey}" }) { itemIdx, item ->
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
    imageUrl: (String?, String) -> String?
) {
    val heroState by heroStateFlow.collectAsState()
    val targetUrl = imageUrl(heroState.item?.backdropPath, "w1280")?.takeIf { it.isNotBlank() }
    val ctx = LocalContext.current

    var previousBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var currentBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var displayedUrl by remember { mutableStateOf<String?>(null) }
    val fadeAlpha = remember { Animatable(1f) }

    DisposableEffect(Unit) {
        onDispose {
            previousBitmap = null
            currentBitmap = null
            displayedUrl = null
        }
    }

    LaunchedEffect(targetUrl) {
        if (targetUrl == null || targetUrl == displayedUrl) return@LaunchedEffect
        val req = ImageRequest.Builder(ctx)
            .data(targetUrl)
            .size(1280, 720)
            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
            .allowHardware(true)
            .build()
        val result = ctx.imageLoader.execute(req)
        if (result is SuccessResult) {
            val nextBitmap = (result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
                ?: return@LaunchedEffect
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
            .fillMaxHeight(0.72f)
    ) {
        val prev = previousBitmap
        val curr = currentBitmap
        if (prev == null && curr == null) {
            Box(modifier = Modifier.fillMaxSize().background(VibesColors.Obsidian))
        }
        if (prev != null) {
            Image(
                bitmap = prev,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (curr != null) {
            Image(
                bitmap = curr,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = fadeAlpha.value }
            )
        }

        // Single GPU-cached vignette pass instead of stacked full-screen Box layers
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val hBrush = Brush.horizontalGradient(
                        0f to VibesColors.Obsidian,
                        0.40f to Color(0xD6000000),
                        0.80f to Color(0x28000000),
                        1f to Color(0x38000000)
                    )
                    val vBrush = Brush.verticalGradient(
                        0f to Color(0x88000000),
                        0.38f to Color.Transparent,
                        0.76f to Color(0xC8000000),
                        1f to VibesColors.Obsidian
                    )
                    onDrawBehind {
                        drawRect(hBrush)
                        drawRect(vBrush)
                    }
                }
        )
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
                    color = Color(0xADFFFFFF),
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
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> Color(0x28FFFFFF)
        else -> Color(0x14FFFFFF)
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> Color(0xADFFFFFF)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(50))
            .background(bg)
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
