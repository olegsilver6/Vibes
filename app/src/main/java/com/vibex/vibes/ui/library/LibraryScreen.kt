package com.vibex.vibes.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberVerticalBringIntoViewSpec
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LibraryMode { FAVORITES, HISTORY }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    mode: LibraryMode,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onOpenDetails: (String, Int) -> Unit
) {
    val app = LocalContext.current.applicationContext as VibesApp
    val scope = rememberCoroutineScope()
    val favoritesFlow = remember(mode) {
        if (mode == LibraryMode.FAVORITES) app.database.favoriteDao().observeAll()
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val historyFlow = remember(mode) {
        if (mode == LibraryMode.HISTORY) app.database.watchHistoryDao().observeAll()
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val favorites by favoritesFlow.collectAsState(initial = emptyList())
    val history by historyFlow.collectAsState(initial = emptyList())
    val settings by app.settingsRepository.settings.collectAsState(initial = AppSettings())

    val count = if (mode == LibraryMode.FAVORITES) favorites.size else history.size
    val hasItems = count > 0
    var showClearConfirm by remember(mode) { mutableStateOf(false) }
    var restoreClearFocus by remember(mode) { mutableStateOf(false) }
    val clearButtonFocus = remember { FocusRequester() }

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
    val scrollState = remember(mode) {
        object {
            var pinToTop = true
            var lastGridRow = -1
            var allowVerticalScroll = true
        }
    }

    DisposableEffect(mode, hasItems) {
        onRegisterMoveDown(
            if (hasItems) {
                {
                    scrollState.pinToTop = true
                    scrollState.allowVerticalScroll = true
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

    val markGridItemFocused: (Int) -> Unit = { gridItemIndex ->
        val row = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == gridItemIndex }?.row ?: gridItemIndex
        scrollState.pinToTop = row <= 1
        if (row != scrollState.lastGridRow) {
            scrollState.lastGridRow = row
            scrollState.allowVerticalScroll = true
        }
    }

    val verticalScrollKeysModifier = Modifier.onPreviewKeyEvent { e ->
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
    }

    val verticalSpec = rememberVerticalBringIntoViewSpec(
        centerFraction = 0.50f,
        shouldPinToTop = { scrollState.pinToTop },
        isAtTop = { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 },
        topScrollRemainingPx = {
            if (gridState.firstVisibleItemIndex == 0) {
                gridState.firstVisibleItemScrollOffset.toFloat()
            } else {
                val avgSize = gridState.layoutInfo.visibleItemsInfo
                    .firstOrNull()?.size?.height?.takeIf { it > 0 } ?: 260
                (gridState.firstVisibleItemIndex * avgSize + gridState.firstVisibleItemScrollOffset).toFloat()
            }
        },
        allowVerticalScroll = { scrollState.allowVerticalScroll }
    )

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
                    onClick = { showClearConfirm = true },
                    modifier = Modifier
                        .focusRequester(clearButtonFocus)
                        .focusProperties { up = navFocusRequester }
                        .onFocusChanged {
                            if (it.isFocused) {
                                scrollState.pinToTop = true
                                scrollState.lastGridRow = 0
                                scrollState.allowVerticalScroll = true
                            }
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
                LocalBringIntoViewSpec provides verticalSpec,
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
                        .then(verticalScrollKeysModifier)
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
                                posterUrl = app.tmdbClient.imageUrlSync(fav.posterPath, "w342", settings.tmdbProxyUrl),
                                rating = fav.rating,
                                imdbRating = imdbRating,
                                year = fav.year,
                                onFocused = { markGridItemFocused(idx + 1) },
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
                            val epCode = FormatUtils.episodeCode(item.lastSeason, item.lastEpisode)
                            val meta = listOf(item.year, epCode, if (item.progressPercent > 0) "${item.progressPercent}%" else "")
                                .filter { it.isNotBlank() }
                                .joinToString("  ·  ")
                            val imdbRating = rememberImdbTitleRating(item.mediaType, item.tmdbId)
                            PosterMediaCard(
                                title = item.title,
                                posterUrl = app.tmdbClient.imageUrlSync(item.posterPath, "w342", settings.tmdbProxyUrl),
                                rating = item.rating,
                                imdbRating = imdbRating,
                                year = meta,
                                onFocused = { markGridItemFocused(idx + 1) },
                                onClick = { onOpenDetails(item.mediaType, item.tmdbId) },
                                modifier = if (idx == 0) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else Modifier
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
                    scope.launch { app.database.clearAllHistory() }
                }
            )
        }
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
                text = "Будет удалена вся история просмотров, включая прогресс фильмов и серий, отметки просмотренных эпизодов, сохранённые раздачи и выбранные дорожки. Избранное останется нетронутым.",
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
                    text = "Отмена",
                    idleContainerColor = VibesColors.ControlMedium,
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusProperties { right = confirmFocus }
                )
                GlassActionButton(
                    text = "Удалить",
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
