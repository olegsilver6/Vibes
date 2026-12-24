package com.vibex.vibes.ui.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PosterMediaCard
import com.vibex.vibes.ui.components.rememberImdbTitleRating
import com.vibex.vibes.ui.components.rememberVerticalBringIntoViewSpec
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.theme.VibesFontFamily

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onOpenDetails: (String, Int) -> Unit,
    vm: SearchViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val recent by vm.recentQueries.collectAsState()
    var inputFocused by remember { mutableStateOf(false) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VibesColors.Obsidian)
            .padding(top = 92.dp, start = 34.dp, end = 34.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x12FFFFFF))
                    .then(
                        if (inputFocused) Modifier.border(1.dp, Color(0xCCFFFFFF), RoundedCornerShape(50))
                        else Modifier
                    )
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = VibesColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Поиск фильмов и сериалов…",
                            color = VibesColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = { vm.onQueryChange(it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = VibesFontFamily,
                            color = VibesColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(VibesColors.TextPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.submitQuery(state.query) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(contentFocusRequester)
                            .focusProperties { up = navFocusRequester }
                            .onFocusChanged { inputFocused = it.isFocused }
                    )
                }
            }

            GlassActionButton(
                text = "Голос",
                onClick = { startVoiceSearch() },
                modifier = Modifier.focusProperties { up = navFocusRequester },
                leadingContent = { tint ->
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                }
            )

            if (state.query.isNotEmpty()) {
                GlassActionButton(
                    text = "Очистить",
                    onClick = { vm.onQueryChange("") },
                    modifier = Modifier.focusProperties { up = navFocusRequester },
                    leadingContent = { tint ->
                        Icon(Icons.Rounded.Clear, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                    }
                )
            }
        }

        if (recent.isNotEmpty() && state.query.isBlank()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                    ClearHistoryChip(onClick = { vm.clearHistory() })
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(recent, key = { it.query }) { item ->
                        RecentChip(
                            text = item.query,
                            onClick = { vm.submitQuery(item.query) }
                        )
                    }
                }
            }
        }

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0x99FFFFFF), strokeWidth = 1.75.dp, modifier = Modifier.size(26.dp))
                }
            }
            state.results.isEmpty() && state.query.trim().length >= 2 -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Ничего не найдено по запросу «${state.query.trim()}»",
                        color = VibesColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            state.results.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Введите название фильма или сериала, либо нажмите «Голос»",
                        color = VibesColors.TextMuted,
                        fontSize = 12.5.sp
                    )
                }
            }
            else -> {
                val gridState = rememberLazyGridState()
                val scrollState = remember(state.query) {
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
                CompositionLocalProvider(LocalBringIntoViewSpec provides verticalSpec) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 146.dp),
                        contentPadding = PaddingValues(top = 20.dp, bottom = 68.dp, start = 14.dp, end = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(state.results, key = { _, it -> it.mediaKey }) { idx, item ->
                            val imdbRating = rememberImdbTitleRating(item.resolvedMediaType, item.id)
                            PosterMediaCard(
                                title = item.displayTitle,
                                posterUrl = vm.imageUrl(item.posterPath, "w342"),
                                rating = item.voteAverage,
                                imdbRating = imdbRating,
                                year = item.year,
                                onFocused = { markGridItemFocused(idx) },
                                onClick = { onOpenDetails(item.resolvedMediaType, item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentChip(
    text: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "recentScale"
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(50))
            .background(if (focused) VibesColors.FocusBorder else Color(0x14FFFFFF))
            .onFocusChanged { focused = it.isFocused }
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
            .padding(horizontal = 15.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (focused) VibesColors.Obsidian else Color(0xB3FFFFFF),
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
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "clearHistoryScale"
    )
    val fg = if (focused) VibesColors.Obsidian else Color(0x99FFFFFF)
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(50))
            .background(if (focused) VibesColors.FocusBorder else Color(0x12FFFFFF))
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerDownReceived = false
            }
            .onKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                        true
                    }
                    KeyEventType.KeyUp -> {
                        val fire = centerDownReceived
                        centerDownReceived = false
                        if (fire) onClick()
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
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
