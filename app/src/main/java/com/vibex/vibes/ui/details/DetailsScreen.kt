package com.vibex.vibes.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.imdb.ImdbRatingRepository
import com.vibex.vibes.data.tmdb.TmdbCastMember
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.ImdbRatingBadge
import com.vibex.vibes.ui.components.LaunchOverlay
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.rememberHorizontalBringIntoViewSpec
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberVerticalBringIntoViewSpec
import com.vibex.vibes.ui.theme.LocalShowRatings
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(
    mediaType: String,
    tmdbId: Int,
    autoLaunch: Boolean,
    initialSeason: Int,
    initialEpisode: Int,
    initialOpenPicker: Boolean = false,
    onBack: () -> Unit,
    onOpenDetails: (String, Int) -> Unit,
    onLaunchPlayer: (PlaybackSession) -> Unit,
    vm: DetailsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val primaryBtnFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var focusedOnce by remember(tmdbId) { mutableStateOf(false) }

    LaunchedEffect(mediaType, tmdbId) {
        vm.load(mediaType, tmdbId, autoLaunch, initialSeason, initialEpisode, initialOpenPicker)
    }

    LaunchedEffect(state.details?.id) {
        if (state.details != null && !focusedOnce && !state.showPicker && state.launchState is LaunchState.Idle) {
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
            .background(VibesColors.Obsidian)
    ) {
        val d = state.details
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
                    CircularProgressIndicator(color = Color(0x99FFFFFF), strokeWidth = 1.75.dp, modifier = Modifier.size(26.dp))
                }
            }
            return@Box
        }

        // Full-bleed backdrop + single GPU-cached vignette pass
        val context = LocalContext.current
        val backdropUrl = vm.imageUrl(d.backdropPath, "w1280")
        val backdropRequest = remember(backdropUrl) {
            backdropUrl?.takeIf { it.isNotBlank() }?.let { url ->
                ImageRequest.Builder(context)
                    .data(url)
                    .size(1280, 720)
                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                    .allowHardware(true)
                    .crossfade(false)
                    .build()
            }
        }
        if (backdropRequest != null) {
            AsyncImage(
                model = backdropRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val hBrush = Brush.horizontalGradient(
                        0f to Color(0xF5000000),
                        0.46f to Color(0xCC000000),
                        0.90f to Color(0x47000000),
                        1f to Color(0x66000000)
                    )
                    val vBrush = Brush.verticalGradient(
                        0f to Color(0x66000000),
                        0.36f to Color(0x28000000),
                        0.72f to Color(0xE0000000),
                        1f to VibesColors.Obsidian
                    )
                    onDrawBehind {
                        drawRect(hBrush)
                        drawRect(vBrush)
                    }
                }
        )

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

        val scrollState = remember {
            object {
                var pinToTop = true
                var lastRowId = "header"
                var lastRowChangeMs = 0L
                var allowVerticalScroll = true
            }
        }
        val focusSection: (FocusRequester, Int, LazyListState?) -> Unit = { target, itemIndex, rowState ->
            scrollState.allowVerticalScroll = true
            if (!runCatching { target.requestFocus() }.isSuccess && itemIndex >= 0) {
                scope.launch {
                    listState.scrollToItem(itemIndex)
                    rowState?.scrollToItem(0)
                    repeat(10) {
                        withFrameNanos { }
                        if (runCatching { target.requestFocus() }.isSuccess) return@launch
                    }
                }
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
        CompositionLocalProvider(LocalBringIntoViewSpec provides verticalSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 30.dp, bottom = 68.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.60f)
                            .padding(start = 48.dp, end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassActionButton(
                            text = "Назад",
                            onClick = onBack,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    scrollState.pinToTop = true
                                    markFocusedRow("header")
                                    if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset > 0) {
                                        scope.launch { listState.animateScrollToItem(0) }
                                    }
                                }
                            },
                            leadingContent = { tint ->
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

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
                        val showRatings = LocalShowRatings.current
                        val titleImdb = rememberImdbTitleRating(d.mediaType, d.id)
                        val metaLine = buildList {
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

                        Text(
                            text = metaLine,
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!d.overview.isNullOrBlank()) {
                            Text(
                                text = d.overview,
                                color = Color(0xCCFFFFFF),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                .then(moveDownFromActionsModifier)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        scrollState.pinToTop = true
                                        markFocusedRow("header")
                                        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset > 0) {
                                            scope.launch { listState.animateScrollToItem(0) }
                                        }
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
                item(key = "seasons") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                        LazyRow(
                            state = seasonsRowState,
                            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(seasons, key = { _, it -> it.seasonNumber }) { sIdx, s ->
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
                                CircularProgressIndicator(color = Color(0x99FFFFFF), strokeWidth = 1.75.dp, modifier = Modifier.size(24.dp))
                            }
                        } else {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalSpec) {
                            LazyRow(
                                state = episodesRowState,
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(state.episodes, key = { _, it -> it.id }) { epIdx, ep ->
                                    val prog = state.episodeProgress[ep.seasonNumber to ep.episodeNumber]?.progressPercent ?: 0
                                    val app = context.applicationContext as VibesApp
                                    val epKey = ImdbRatingRepository.episodeKey(d.id, ep.seasonNumber, ep.episodeNumber)
                                    val epImdb by app.imdbRatingRepository.observeRating(epKey).collectAsState(initial = null)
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
                item(key = "cast") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "В ролях",
                            color = Color(0xCCFFFFFF),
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
                            itemsIndexed(cast, key = { _, it -> it.id }) { idx, actor ->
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
                item(key = "related") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Похожее",
                            color = Color(0xCCFFFFFF),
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
                            itemsIndexed(related, key = { _, it -> it.id }) { idx, rel ->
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
                selectedTorrent = state.selectedTorrent,
                files = state.torrentFiles,
                isLoadingFiles = state.isLoadingFiles,
                errorMessage = state.pickerError,
                onSelectTorrent = { vm.selectTorrent(it) },
                onSelectFile = { vm.selectFile(it) },
                onBackToList = { vm.backToTorrentList() },
                onDismiss = { vm.closePicker() }
            )
        }

        LaunchOverlay(
            state = state.launchState,
            movieTitle = d.displayTitle,
            onCancel = { vm.cancelLaunch() }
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "seasonScale"
    )
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> Color(0x28FFFFFF)
        else -> Color(0x12FFFFFF)
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> Color(0xA6FFFFFF)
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.035f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "epScale"
    )
    val shape = RoundedCornerShape(10.dp)
    val imageRequest = remember(stillUrl) {
        stillUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(500, 281)
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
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
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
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
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(VibesColors.ElevatedSurface)
                .then(
                    if (focused) Modifier.border(1.25.dp, Color(0xE6FFFFFF), shape) else Modifier
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = episode.name,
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
                    tint = Color(0xE6FFFFFF),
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
                        .background(Color(0x4D000000))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressPercent / 100f)
                            .height(2.dp)
                            .background(Color(0xE6FFFFFF))
                    )
                }
            }
        }
        Text(
            text = "${episode.episodeNumber}. ${episode.name.ifBlank { "Серия ${episode.episodeNumber}" }}",
            color = if (focused) VibesColors.TextPrimary else Color(0xB3FFFFFF),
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.07f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "castScale"
    )
    val photoReq = remember(photoUrl) {
        photoUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(185, 278)
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                .allowHardware(true)
                .crossfade(150)
                .build()
        }
    }
    Column(
        modifier = modifier
            .width(96.dp)
            .height(126.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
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
                .background(VibesColors.ElevatedSurface)
                .then(
                    if (focused) Modifier.border(1.5.dp, Color(0xE6FFFFFF), CircleShape) else Modifier
                )
        ) {
            if (photoReq != null) {
                AsyncImage(
                    model = photoReq,
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(
            text = actor.name,
            color = if (focused) VibesColors.TextPrimary else Color(0xB3FFFFFF),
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
                color = if (focused) Color(0x99FFFFFF) else VibesColors.TextMuted,
                fontSize = 9.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
