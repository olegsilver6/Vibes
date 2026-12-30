package com.vibex.vibes.ui.library

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.vibex.vibes.data.db.WatchHistoryEntity
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import com.vibex.vibes.ui.components.FROSTED_REVEAL_DURATION_MS
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PlaceholderPainter
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberTvGridScrollController
import com.vibex.vibes.ui.components.supportsNativeBackdropBlur
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LibraryMode { FAVORITES, HISTORY }

internal fun resolvePostDeleteFocusIndex(deletedIndex: Int, previousSize: Int): Int? =
    if (previousSize <= 1) null else deletedIndex.coerceAtMost(previousSize - 2).coerceAtLeast(0)

internal fun formatHistoryCardMeta(item: WatchHistoryEntity): String {
    val epCode = FormatUtils.episodeCode(item.lastSeason, item.lastEpisode)
    val showPercent = PlaybackCompletion.shouldShowInProgressPercent(
        isTv = item.mediaType == "tv",
        positionMs = item.positionMs,
        durationMs = item.durationMs,
        progressPercent = item.progressPercent
    )
    val percentLabel = if (showPercent) "${item.progressPercent}%" else ""
    return (if (epCode.isNotEmpty()) listOf(epCode, percentLabel) else listOf(item.year, percentLabel))
        .filter { it.isNotBlank() }
        .joinToString("  ·  ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    mode: LibraryMode,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onRegisterBackHandler: ((() -> Boolean)?) -> Unit = {},
    onOpenDetails: (String, Int) -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val scope = rememberCoroutineScope()
    val favorites by if (mode == LibraryMode.FAVORITES) {
        vm.favorites.collectAsState()
    } else {
        remember { mutableStateOf(emptyList()) }
    }
    val history by if (mode == LibraryMode.HISTORY) {
        vm.history.collectAsState()
    } else {
        remember { mutableStateOf(emptyList()) }
    }
    val proxyUrl by vm.tmdbProxyUrl.collectAsState()

    val count = if (mode == LibraryMode.FAVORITES) favorites.size else history.size
    val hasItems = count > 0
    var showClearConfirm by remember(mode) { mutableStateOf(false) }
    var restoreClearFocus by remember(mode) { mutableStateOf(false) }
    val clearButtonFocus = remember { FocusRequester() }
    var editingMediaKey by remember(mode) { mutableStateOf<String?>(null) }
    var pendingFocusAfterDelete by remember(mode) { mutableStateOf<Pair<String, Int>?>(null) }
    val deleteTargetFocusRequester = remember { FocusRequester() }

    val postDeleteTargetIndex = pendingFocusAfterDelete
        ?.takeIf { (deletedKey, _) -> history.none { it.mediaKey == deletedKey } }
        ?.second
        ?.let { idx -> if (history.isEmpty()) null else idx.coerceIn(0, history.lastIndex) }

    DisposableEffect(mode, editingMediaKey != null) {
        onRegisterBackHandler(
            if (mode == LibraryMode.HISTORY && editingMediaKey != null) {
                {
                    editingMediaKey = null
                    true
                }
            } else null
        )
        onDispose { onRegisterBackHandler(null) }
    }

    LaunchedEffect(history, pendingFocusAfterDelete) {
        val pending = pendingFocusAfterDelete ?: return@LaunchedEffect
        val (deletedKey, _) = pending
        if (history.none { it.mediaKey == deletedKey }) {
            if (history.isNotEmpty()) {
                withFrameNanos { }
                runCatching { deleteTargetFocusRequester.requestFocus() }
            }
            pendingFocusAfterDelete = null
        }
    }

    LaunchedEffect(restoreClearFocus) {
        if (restoreClearFocus) {
            restoreClearFocus = false
            withFrameNanos { }
            runCatching { clearButtonFocus.requestFocus() }
        }
    }

    LaunchedEffect(mode, hasItems) {
        delay(60)
        if (hasItems) {
            runCatching { contentFocusRequester.requestFocus() }
        } else {
            runCatching { navFocusRequester.requestFocus() }
        }
    }

    val gridState = rememberLazyGridState()
    val scrollController = rememberTvGridScrollController(
        gridState = gridState,
        key = mode,
        centerFraction = 0.50f
    )

    DisposableEffect(mode, hasItems) {
        onRegisterMoveDown(
            if (hasItems) {
                {
                    scrollController.pinHeaderToTop()
                    if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                        scope.launch {
                            gridState.animateScrollToItem(0)
                            withFrameNanos { }
                            runCatching { contentFocusRequester.requestFocus() }
                        }
                    }
                    true
                }
            } else null
        )
        onDispose { onRegisterMoveDown(null) }
    }

    val headerContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = if (mode == LibraryMode.FAVORITES) "Избранное" else "История",
                    color = VibesColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "$count",
                    color = VibesColors.TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(bottom = 1.dp)
                )
            }

            if (mode == LibraryMode.HISTORY && history.isNotEmpty()) {
                GlassActionButton(
                    text = "Очистить",
                    onClick = {
                        editingMediaKey = null
                        showClearConfirm = true
                    },
                    modifier = Modifier
                        .focusRequester(clearButtonFocus)
                        .focusProperties { up = navFocusRequester }
                        .onFocusChanged {
                            if (it.isFocused) scrollController.pinHeaderToTop()
                        }
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!hasItems) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 92.dp, start = 48.dp, end = 48.dp)
            ) {
                headerContent()
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (mode == LibraryMode.FAVORITES) {
                        "В избранном пока пусто. Добавляйте фильмы и сериалы на их карточке."
                    } else {
                        "История просмотров пока пуста."
                    },
                    color = VibesColors.TextMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides scrollController.verticalSpec,
                LocalIsScrolling provides { gridState.isScrollInProgress }
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 146.dp),
                    contentPadding = PaddingValues(top = 92.dp, bottom = 68.dp, start = 48.dp, end = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(scrollController.previewKeysModifier)
                ) {
                    item(
                        key = "library_header",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "header"
                    ) {
                        headerContent()
                    }

                    if (mode == LibraryMode.FAVORITES) {
                        itemsIndexed(
                            items = favorites,
                            key = { _, it -> it.mediaKey },
                            contentType = { _, _ -> "poster_card" }
                        ) { idx, fav ->
                            val imdbRating = rememberImdbTitleRating(fav.mediaType, fav.tmdbId)
                            PosterMediaCard(
                                title = fav.title,
                                posterUrl = remember(fav.posterPath, proxyUrl) { vm.imageUrl(fav.posterPath, "w342") },
                                imdbRating = imdbRating,
                                year = fav.year,
                                onFocused = { scrollController.markGridItemFocused(idx + 1) },
                                onClick = { onOpenDetails(fav.mediaType, fav.tmdbId) },
                                modifier = if (idx == 0) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else Modifier
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = history,
                            key = { _, it -> it.mediaKey },
                            contentType = { _, _ -> "poster_card" }
                        ) { idx, item ->
                            val meta = remember(item) { formatHistoryCardMeta(item) }
                            val imdbRating = rememberImdbTitleRating(item.mediaType, item.tmdbId)
                            val isDeleteMode = editingMediaKey == item.mediaKey
                            val cardModifier = Modifier
                                .then(if (idx == 0) Modifier.focusRequester(contentFocusRequester) else Modifier)
                                .then(if (idx == postDeleteTargetIndex) Modifier.focusRequester(deleteTargetFocusRequester) else Modifier)
                            PosterMediaCard(
                                title = item.title,
                                posterUrl = remember(item.posterPath, proxyUrl) { vm.imageUrl(item.posterPath, "w342") },
                                imdbRating = imdbRating,
                                year = meta,
                                onFocused = { scrollController.markGridItemFocused(idx + 1) },
                                onFocusChanged = { isFocused ->
                                    if (!isFocused && editingMediaKey == item.mediaKey) {
                                        editingMediaKey = null
                                    }
                                },
                                onLongClick = {
                                    if (!isDeleteMode) {
                                        editingMediaKey = item.mediaKey
                                    }
                                },
                                onClick = {
                                    if (isDeleteMode) {
                                        editingMediaKey = null
                                        pendingFocusAfterDelete = resolvePostDeleteFocusIndex(idx, history.size)
                                            ?.let { item.mediaKey to it }
                                        vm.deleteHistoryItem(item.mediaKey)
                                    } else {
                                        editingMediaKey = null
                                        onOpenDetails(item.mediaType, item.tmdbId)
                                    }
                                },
                                posterBorderColor = if (isDeleteMode) VibesColors.ButtonDangerTextIdle else VibesColors.TextEmphasis,
                                posterOverlay = { imageRequest ->
                                    HistoryCardDeleteOverlay(
                                        visible = isDeleteMode,
                                        imageRequest = imageRequest
                                    )
                                },
                                modifier = cardModifier
                            )
                        }
                    }
                }
            }
        }

        if (showClearConfirm && mode == LibraryMode.HISTORY) {
            ClearHistoryConfirmDialog(
                onDismiss = {
                    showClearConfirm = false
                    restoreClearFocus = true
                },
                onConfirm = {
                    showClearConfirm = false
                    restoreClearFocus = false
                    vm.clearAllHistory()
                }
            )
        }
    }
}

@Composable
private fun BoxScope.HistoryCardDeleteOverlay(
    visible: Boolean,
    imageRequest: ImageRequest?
) {
    val reveal by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = FROSTED_REVEAL_DURATION_MS,
            easing = FastOutSlowInEasing
        ),
        label = "historyDeleteReveal"
    )
    if (reveal <= 0.01f) return

    if (supportsNativeBackdropBlur() && imageRequest != null) {
        val blurPx = with(LocalDensity.current) { 14.dp.toPx() }
        val blurEffect = remember(blurPx) {
            BlurEffect(blurPx, blurPx, TileMode.Clamp)
        }
        AsyncImage(
            model = imageRequest,
            contentDescription = null,
            placeholder = PlaceholderPainter,
            error = PlaceholderPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = reveal
                    renderEffect = blurEffect
                }
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = reveal }
                .background(VibesColors.BackdropTint)
                .background(VibesColors.FrostedModalTint)
        )
    } else {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = reveal }
                .background(VibesColors.GlassDrawer)
                .background(VibesColors.FrostedCardTint)
        )
    }

    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .graphicsLayer {
                alpha = reveal
                val s = 0.88f + 0.12f * reveal
                scaleX = s
                scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(VibesColors.ButtonDangerFocused, CircleShape)
                .border(1.dp, VibesColors.GlassLight, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Удалить",
                tint = VibesColors.FocusSurfacePure,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Удалить",
            color = VibesColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun ClearHistoryConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    FrostedModalOverlay(
        onDismiss = onDismiss,
        initialFocusRequester = cancelFocus
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .padding(horizontal = 32.dp)
                .frostedModalSurface(RoundedCornerShape(20.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Очистить историю?",
                color = VibesColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Будет удалена вся история просмотров, включая прогресс фильмов и серий, отметки просмотренных эпизодов, сохранённые источники и выбранные дорожки. Избранное останется нетронутым.",
                color = VibesColors.TextBodySoft,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassActionButton(
                    text = "Нет, отменить",
                    idleContainerColor = VibesColors.ControlMedium,
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusProperties { right = confirmFocus }
                )
                GlassActionButton(
                    text = "Да, очистить",
                    destructive = true,
                    onClick = onConfirm,
                    modifier = Modifier
                        .focusRequester(confirmFocus)
                        .focusProperties { left = cancelFocus }
                )
            }
        }
    }
}
