package com.vibex.vibes.ui.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.LocalIsScrolling
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.TvDelayedTextField
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberTvGridScrollController
import com.vibex.vibes.ui.components.tvClickable
import com.vibex.vibes.ui.components.tvFocusScale
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.VibesFontFamily
import com.vibex.vibes.ui.theme.opticalButtonText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ChipScaleSpec = tween<Float>(durationMillis = 90, easing = FastOutSlowInEasing)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onRegisterMoveDown: ((() -> Boolean)?) -> Unit = {},
    onOpenDetails: (String, Int) -> Unit,
    vm: SearchViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val recent by vm.recentQueries.collectAsState()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val scrollController = rememberTvGridScrollController(
        gridState = gridState,
        centerFraction = 0.50f
    )
    val pinHeaderToTop = scrollController.pinHeaderToTop

    DisposableEffect(Unit) {
        onRegisterMoveDown {
            pinHeaderToTop()
            if (!runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                scope.launch {
                    gridState.animateScrollToItem(0)
                    withFrameNanos { }
                    runCatching { contentFocusRequester.requestFocus() }
                }
            }
            true
        }
        onDispose { onRegisterMoveDown(null) }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                vm.submitQuery(spoken)
            }
        }
    }

    val startVoiceSearch = {
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Назовите фильм или сериал")
            }
            voiceLauncher.launch(intent)
        }
    }

    val showRecent = recent.isNotEmpty() && state.query.isBlank()
    val resultStartIndex = 1 + (if (showRecent) 1 else 0)
    val markGridItemFocused = scrollController.markGridItemFocused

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
                key = "search_bar",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "search_bar"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VoiceCircleButton(
                        onClick = { startVoiceSearch() },
                        onFocused = pinHeaderToTop,
                        modifier = Modifier.focusProperties { up = navFocusRequester }
                    )

                    DelayedSearchInput(
                        query = state.query,
                        onQueryChange = { vm.onQueryChange(it) },
                        onSubmit = { vm.submitQuery(it) },
                        boxFocusRequester = contentFocusRequester,
                        navFocusRequester = navFocusRequester,
                        onFocused = pinHeaderToTop,
                        modifier = Modifier.weight(1f)
                    )

                    if (state.query.isNotEmpty()) {
                        GlassActionButton(
                            text = "Очистить",
                            onClick = { vm.onQueryChange("") },
                            modifier = Modifier
                                .focusProperties { up = navFocusRequester }
                                .onFocusChanged { if (it.isFocused) pinHeaderToTop() },
                            leadingContent = { tint ->
                                Icon(Icons.Rounded.Clear, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                            }
                        )
                    }
                }
            }

            if (showRecent) {
                item(
                    key = "recent",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "recent"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Недавние",
                                color = VibesColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            ClearHistoryChip(
                                onClick = { vm.clearHistory() },
                                onFocused = pinHeaderToTop
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(recent, key = { it.query }, contentType = { "recent_chip" }) { item ->
                                RecentChip(
                                    text = item.query,
                                    onClick = { vm.submitQuery(item.query) },
                                    onFocused = pinHeaderToTop
                                )
                            }
                        }
                    }
                }
            }

            when {
                state.isLoading -> {
                    item(
                        key = "loading",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "status"
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = VibesColors.TextSecondary,
                                strokeWidth = 1.75.dp,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                state.results.isEmpty() && state.query.trim().length >= 2 -> {
                    item(
                        key = "empty_results",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "status"
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Ничего не найдено по запросу «${state.query.trim()}»",
                                color = VibesColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                state.results.isEmpty() -> {
                    item(
                        key = "empty_prompt",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "status"
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Введите название фильма или сериала, либо нажмите на микрофон",
                                color = VibesColors.TextMuted,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
                else -> {
                    itemsIndexed(
                        items = state.results,
                        key = { _, it -> it.mediaKey },
                        contentType = { _, _ -> "poster_card" }
                    ) { idx, item ->
                        val imdbRating = rememberImdbTitleRating(item.resolvedMediaType, item.id)
                        PosterMediaCard(
                            title = item.displayTitle,
                            posterUrl = vm.imageUrl(item.posterPath, "w342"),
                            imdbRating = imdbRating,
                            year = item.year,
                            onFocused = { markGridItemFocused(idx + resultStartIndex) },
                            onClick = {
                                vm.onResultOpened()
                                onOpenDetails(item.resolvedMediaType, item.id)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceCircleButton(
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = if (focused) VibesColors.FocusBorder else VibesColors.ControlMedium
    val tint = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis

    Box(
        modifier = modifier
            .size(42.dp)
            .zIndex(if (focused) 1f else 0f)
            .tvFocusScale(focused = focused, focusedScale = 1.06f, animationSpec = ChipScaleSpec)
            .background(bgColor, CircleShape)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    if (isFocused) onFocused()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = "Голосовой поиск",
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DelayedSearchInput(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    boxFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvDelayedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = "Поиск фильмов и сериалов…",
        modifier = modifier,
        imeAction = ImeAction.Search,
        onImeAction = { onSubmit(query) },
        shape = PillShape,
        height = 42.dp,
        contentPadding = PaddingValues(horizontal = 18.dp),
        fontSize = 13.sp,
        boxFocusRequester = boxFocusRequester,
        upFocusRequester = navFocusRequester,
        onFocused = onFocused,
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = VibesColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    )
}

@Composable
private fun RecentChip(
    text: String,
    onClick: () -> Unit,
    onFocused: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .tvFocusScale(focused = focused, focusedScale = 1.03f, animationSpec = ChipScaleSpec)
            .background(if (focused) VibesColors.FocusBorder else VibesColors.ControlIdleSubtle, PillShape)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    if (isFocused) onFocused()
                }
            )
            .padding(horizontal = 15.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (focused) VibesColors.Obsidian else VibesColors.TextChip,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}

@Composable
private fun ClearHistoryChip(
    onClick: () -> Unit,
    onFocused: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fg = if (focused) VibesColors.Obsidian else VibesColors.TextSecondary
    Row(
        modifier = Modifier
            .tvFocusScale(focused = focused, focusedScale = 1.03f, animationSpec = ChipScaleSpec)
            .background(if (focused) VibesColors.FocusBorder else VibesColors.InputSurface, PillShape)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { isFocused ->
                    focused = isFocused
                    if (isFocused) onFocused()
                }
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "Очистить историю",
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}
