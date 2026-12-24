package com.vibex.vibes.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PosterMediaCard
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

    LaunchedEffect(mode, hasItems) {
        delay(60)
        if (hasItems) {
            runCatching { contentFocusRequester.requestFocus() }
        } else {
            runCatching { navFocusRequester.requestFocus() }
        }
    }

    val gridState = rememberLazyGridState()
    DisposableEffect(mode, hasItems) {
        onRegisterMoveDown(
            if (hasItems) {
                {
                    if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                        scope.launch {
                            gridState.scrollToItem(0)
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
    val scrollState = remember(mode) {
        object {
            var lastGridRow = -1
            var lastRowChangeMs = 0L
            var allowVerticalScroll = true
        }
    }
    val markGridItemFocused: (Int) -> Unit = { idx ->
        val row = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }?.row ?: idx
        val now = android.os.SystemClock.uptimeMillis()
        if (row != scrollState.lastGridRow) {
            scrollState.lastGridRow = row
            scrollState.lastRowChangeMs = now
            scrollState.allowVerticalScroll = true
        } else if (now - scrollState.lastRowChangeMs > 280L) {
            scrollState.allowVerticalScroll = false
        }
    }
    val verticalSpec = rememberVerticalBringIntoViewSpec(
        centerFraction = 0.50f,
        allowVerticalScroll = { scrollState.allowVerticalScroll }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VibesColors.Obsidian)
            .padding(top = 92.dp, start = 34.dp, end = 34.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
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
                    onClick = { scope.launch { app.database.watchHistoryDao().clearAll() } },
                    modifier = Modifier.focusProperties { up = navFocusRequester }
                )
            }
        }

        if (mode == LibraryMode.FAVORITES) {
            if (favorites.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "В избранном пока пусто. Добавляйте фильмы и сериалы на их карточке.",
                        color = VibesColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                CompositionLocalProvider(LocalBringIntoViewSpec provides verticalSpec) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 146.dp),
                        contentPadding = PaddingValues(top = 20.dp, bottom = 68.dp, start = 14.dp, end = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(favorites, key = { _, it -> it.mediaKey }) { idx, fav ->
                            val imdbRating = rememberImdbTitleRating(fav.mediaType, fav.tmdbId)
                            PosterMediaCard(
                                title = fav.title,
                                posterUrl = app.tmdbClient.imageUrlSync(fav.posterPath, "w342", settings.tmdbProxyUrl),
                                rating = fav.rating,
                                imdbRating = imdbRating,
                                year = fav.year,
                                onFocused = { markGridItemFocused(idx) },
                                onClick = { onOpenDetails(fav.mediaType, fav.tmdbId) },
                                modifier = if (idx == 0) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else Modifier
                            )
                        }
                    }
                }
            }
        } else {
            if (history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "История просмотров пока пуста.",
                        color = VibesColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                CompositionLocalProvider(LocalBringIntoViewSpec provides verticalSpec) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 146.dp),
                        contentPadding = PaddingValues(top = 20.dp, bottom = 68.dp, start = 14.dp, end = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(history, key = { _, it -> it.mediaKey }) { idx, item ->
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
                                onFocused = { markGridItemFocused(idx) },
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
    }
}
