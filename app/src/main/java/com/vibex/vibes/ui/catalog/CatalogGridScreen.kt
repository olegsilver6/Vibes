package com.vibex.vibes.ui.catalog

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberTvGridScrollController
import com.vibex.vibes.ui.theme.VibesColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CatalogGridScreen(
    feedKey: String,
    title: String,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onOpenDetails: (String, Int) -> Unit,
    vm: CatalogGridViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val restoreFocusRequester = remember { FocusRequester() }
    var initialFocusDone by remember(feedKey) { mutableStateOf(false) }

    val scrollController = rememberTvGridScrollController(
        gridState = gridState,
        key = feedKey,
        centerFraction = 0.50f
    )

    val focusContent: () -> Boolean = {
        val lastKey = vm.lastFocusedKey
        val restored = lastKey != null && runCatching { restoreFocusRequester.requestFocus() }.isSuccess
        if (restored) {
            true
        } else if (runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
            true
        } else {
            scope.launch {
                gridState.animateScrollToItem(0)
                withFrameNanos { }
                if (!runCatching { restoreFocusRequester.requestFocus() }.isSuccess) {
                    if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                        runCatching { navFocusRequester.requestFocus() }
                    }
                }
            }
            true
        }
    }

    LaunchedEffect(feedKey) {
        vm.load(feedKey)
    }

    LaunchedEffect(state.isInitialLoading, state.items.isNotEmpty()) {
        if (!state.isInitialLoading && state.items.isNotEmpty() && !initialFocusDone) {
            initialFocusDone = true
            withFrameNanos { }
            focusContent()
        }
    }

    LaunchedEffect(gridState, state.items.size, state.hasMore, state.isLoadingMore) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisibleIdx ->
                if (lastVisibleIdx >= 0 &&
                    state.items.isNotEmpty() &&
                    state.hasMore &&
                    !state.isLoadingMore &&
                    lastVisibleIdx >= state.items.size - CatalogGridViewModel.PREFETCH_THRESHOLD
                ) {
                    vm.loadNextPage()
                }
            }
    }

    DisposableEffect(feedKey, state.items.isNotEmpty()) {
        onRegisterMoveDown(
            if (state.items.isNotEmpty()) {
                {
                    scrollController.pinHeaderToTop()
                    focusContent()
                }
            } else null
        )
        onDispose { onRegisterMoveDown(null) }
    }

    val headerContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = title.ifBlank { "Каталог" },
                color = VibesColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium
            )
            if (state.items.isNotEmpty()) {
                Text(
                    text = "${state.items.size}",
                    color = VibesColors.TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(bottom = 1.dp)
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.isInitialLoading && state.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 92.dp, start = 48.dp, end = 48.dp)
                ) {
                    headerContent()
                }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = VibesColors.TextSecondary,
                        strokeWidth = 1.75.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            state.error != null && state.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 92.dp, start = 48.dp, end = 48.dp)
                ) {
                    headerContent()
                }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = state.error.orEmpty(),
                            color = VibesColors.TextSecondary,
                            fontSize = 13.5.sp
                        )
                        GlassActionButton(
                            text = "Повторить",
                            primary = true,
                            onClick = { vm.load(feedKey, force = true) },
                            modifier = Modifier.focusRequester(contentFocusRequester)
                        )
                    }
                }
            }
            else -> {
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
                            key = "catalog_header",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "header"
                        ) {
                            headerContent()
                        }

                        itemsIndexed(
                            items = state.items,
                            key = { _, it -> it.mediaKey },
                            contentType = { _, _ -> "poster_card" }
                        ) { idx, item ->
                            val imdbRating = rememberImdbTitleRating(item.resolvedMediaType, item.id)
                            var cardMod: Modifier = Modifier
                            if (idx == 0) {
                                cardMod = cardMod.focusRequester(contentFocusRequester)
                            }
                            if (vm.lastFocusedKey == item.mediaKey) {
                                cardMod = cardMod.focusRequester(restoreFocusRequester)
                            }
                            PosterMediaCard(
                                title = item.displayTitle,
                                posterUrl = remember(item.posterPath, state.tmdbProxyUrl) {
                                    vm.imageUrl(item.posterPath, "w342")
                                },
                                imdbRating = imdbRating,
                                year = item.year,
                                onFocused = {
                                    vm.lastFocusedKey = item.mediaKey
                                    scrollController.markGridItemFocused(idx + 1)
                                    if (idx >= state.items.size - CatalogGridViewModel.PREFETCH_THRESHOLD) {
                                        vm.loadNextPage()
                                    }
                                },
                                onClick = { onOpenDetails(item.resolvedMediaType, item.id) },
                                modifier = cardMod
                            )
                        }

                        if (state.isLoadingMore) {
                            item(
                                key = "loading_more",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "loading_more"
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = VibesColors.TextSecondary,
                                        strokeWidth = 1.75.dp,
                                        modifier = Modifier.size(22.dp)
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
