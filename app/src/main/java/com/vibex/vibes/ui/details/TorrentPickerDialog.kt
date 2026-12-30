package com.vibex.vibes.ui.details

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils

private data class QualityBadgeSpec(
    val label: String,
    val bgUnfocused: Color,
    val fgUnfocused: Color,
    val bgFocused: Color,
    val fgFocused: Color
)

@Composable
fun TorrentPickerDialog(
    title: String,
    isLoading: Boolean,
    results: List<JacRedResult>,
    errorMessage: String?,
    onSelectTorrent: (JacRedResult) -> Unit,
    onDismiss: () -> Unit,
    targetEpisodeLabel: String? = null,
    precomputedEntries: List<TorrentPickerEntry>? = null
) {
    val firstRowFocus = remember { FocusRequester() }
    val closeBtnFocus = remember { FocusRequester() }
    val torrentListState = rememberLazyListState()
    val allEntries = precomputedEntries ?: remember(results) { TorrentPickerFilter.prepare(results) }
    val facets = remember(allEntries) { TorrentPickerFilter.computeFacets(allEntries) }
    val availableQualities = facets.qualities
    val showHdrToggle = facets.hasHdrMix
    val availableAudioFilters = facets.audioFilters

    var sortMode by remember(results) { mutableStateOf(TorrentSortMode.BEST) }
    var qualityFilter by remember(results) { mutableStateOf(TorrentQualityFilter.ALL) }
    var hdrOnly by remember(results) { mutableStateOf(false) }
    var audioFilter by remember(results) { mutableStateOf(TorrentAudioFilter.ALL) }

    val filteredEntries = remember(allEntries, sortMode, qualityFilter, hdrOnly, audioFilter) {
        TorrentPickerFilter.apply(
            entries = allEntries,
            sortMode = sortMode,
            qualityFilter = qualityFilter,
            hdrOnly = hdrOnly,
            audioFilter = audioFilter
        )
    }
    val hasActiveFilters = qualityFilter != TorrentQualityFilter.ALL ||
        hdrOnly ||
        audioFilter != TorrentAudioFilter.ALL

    LaunchedEffect(sortMode, qualityFilter, hdrOnly, audioFilter) {
        torrentListState.scrollToItem(0)
    }

    FrostedModalOverlay(
        onDismiss = onDismiss,
        initialFocusRequester = closeBtnFocus
    ) {
        LaunchedEffect(isLoading, allEntries.size) {
            if (isLoading) {
                repeat(4) {
                    withFrameNanos { }
                    if (runCatching { closeBtnFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            } else {
                val target = if (allEntries.isNotEmpty()) firstRowFocus else closeBtnFocus
                repeat(4) {
                    withFrameNanos { }
                    if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.84f)
                .frostedModalSurface(RoundedCornerShape(20.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 30.dp, vertical = 26.dp)
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (!targetEpisodeLabel.isNullOrBlank()) "Выбор источника · $targetEpisodeLabel" else "Выбор источника",
                                color = VibesColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (!isLoading && allEntries.isNotEmpty()) {
                                val countLabel = if (filteredEntries.size == allEntries.size) {
                                    "Найдено: ${allEntries.size}"
                                } else {
                                    "${filteredEntries.size} из ${allEntries.size}"
                                }
                                Text(
                                    text = countLabel,
                                    color = VibesColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }
                        Text(
                            text = title,
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    GlassActionButton(
                        text = "Закрыть",
                        idleContainerColor = VibesColors.ControlMedium,
                        modifier = Modifier.focusRequester(closeBtnFocus),
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 0.5.dp, color = VibesColors.GlassBorder)
                if (!isLoading && allEntries.size > 1) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "sort") {
                            PickerFilterChip(
                                label = "Сортировка: ${sortMode.label}",
                                active = sortMode != TorrentSortMode.BEST,
                                onClick = { sortMode = sortMode.next() }
                            )
                        }
                        if (availableQualities.size > 2) {
                            items(availableQualities, key = { "q_${it.name}" }) { q ->
                                PickerFilterChip(
                                    label = q.label,
                                    active = qualityFilter == q,
                                    onClick = { qualityFilter = q }
                                )
                            }
                        }
                        if (showHdrToggle) {
                            item(key = "hdr") {
                                PickerFilterChip(
                                    label = "HDR / DV",
                                    active = hdrOnly,
                                    onClick = { hdrOnly = !hdrOnly }
                                )
                            }
                        }
                        if (availableAudioFilters.size > 1) {
                            item(key = "audio") {
                                PickerFilterChip(
                                    label = "Озвучка: ${audioFilter.label}",
                                    active = audioFilter != TorrentAudioFilter.ALL,
                                    onClick = {
                                        val idx = availableAudioFilters.indexOf(audioFilter).coerceAtLeast(0)
                                        audioFilter = availableAudioFilters[(idx + 1) % availableAudioFilters.size]
                                    }
                                )
                            }
                        }
                        if (hasActiveFilters) {
                            item(key = "reset") {
                                PickerFilterChip(
                                    label = "Сбросить",
                                    active = false,
                                    onClick = {
                                        qualityFilter = TorrentQualityFilter.ALL
                                        hdrOnly = false
                                        audioFilter = TorrentAudioFilter.ALL
                                    }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    Spacer(modifier = Modifier.height(14.dp))
                }

                when {
                    isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = VibesColors.TextSecondary, strokeWidth = 1.75.dp, modifier = Modifier.size(26.dp))
                                Text(
                                    text = "Поиск источников…",
                                    color = VibesColors.TextSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }

                    allEntries.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = errorMessage ?: "Раздачи не найдены",
                                color = VibesColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    filteredEntries.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Нет источников по выбранным фильтрам",
                                color = VibesColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            state = torrentListState,
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(filteredEntries, key = { _, it -> it.item.uniqueKey }) { idx, entry ->
                                val item = entry.item
                                val analyzed = entry.analyzed
                                val badges = remember(entry) {
                                    buildList {
                                        when {
                                            analyzed.resolution >= 2160 -> add(
                                                QualityBadgeSpec(
                                                    label = "4K",
                                                    bgUnfocused = VibesColors.Badge4kBg,
                                                    fgUnfocused = VibesColors.Badge4kFg,
                                                    bgFocused = VibesColors.Badge4kBgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution >= 1080 -> add(
                                                QualityBadgeSpec(
                                                    label = "1080p",
                                                    bgUnfocused = VibesColors.Badge1080Bg,
                                                    fgUnfocused = VibesColors.Badge1080Fg,
                                                    bgFocused = VibesColors.Badge1080BgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution >= 720 -> add(
                                                QualityBadgeSpec(
                                                    label = "720p",
                                                    bgUnfocused = VibesColors.Badge720Bg,
                                                    fgUnfocused = VibesColors.Badge720Fg,
                                                    bgFocused = VibesColors.Badge720BgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution > 0 -> add(
                                                QualityBadgeSpec(
                                                    label = "SD",
                                                    bgUnfocused = VibesColors.BadgeSdBg,
                                                    fgUnfocused = VibesColors.BadgeSdFg,
                                                    bgFocused = VibesColors.BadgeSdBgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                        }
                                        if (entry.hasDv) {
                                            add(
                                                QualityBadgeSpec(
                                                    label = "DV",
                                                    bgUnfocused = VibesColors.BadgeDvBg,
                                                    fgUnfocused = VibesColors.BadgeDvFg,
                                                    bgFocused = VibesColors.BadgeDvBgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                        } else if (analyzed.isHdr) {
                                            add(
                                                QualityBadgeSpec(
                                                    label = "HDR",
                                                    bgUnfocused = VibesColors.BadgeHdrBg,
                                                    fgUnfocused = VibesColors.BadgeHdrFg,
                                                    bgFocused = VibesColors.BadgeHdrBgFocused,
                                                    fgFocused = Color.White
                                                )
                                            )
                                        }
                                    }
                                }
                                val subMeta = buildList {
                                    add("${FormatUtils.formatBytes(item.size)}  ·  ${item.seeders} сидов  ·  ${item.peers} пиров")
                                    if (analyzed.isDub) add("DUB")
                                    if (item.tracker.isNotBlank()) add(item.tracker)
                                }.joinToString("  ·  ")
                                PickerRowCard(
                                    title = item.title,
                                    subtitle = subMeta,
                                    badges = badges,
                                    modifier = if (idx == 0) Modifier.focusRequester(firstRowFocus) else Modifier,
                                    onClick = { onSelectTorrent(item) }
                                )
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun PickerFilterChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val fg = when {
        focused -> VibesColors.Obsidian
        active -> VibesColors.TextPrimary
        else -> VibesColors.TextChip
    }
    val bg = when {
        focused -> VibesColors.FocusBorder
        active -> VibesColors.ControlSelected
        else -> VibesColors.ControlIdleSubtle
    }
    Box(
        modifier = Modifier
            .background(bg, PillShape)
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
            .padding(horizontal = 13.dp, vertical = 6.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = if (active || focused) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.opticalButtonText()
        )
    }
}

@Composable
private fun PickerRowCard(
    title: String,
    subtitle: String,
    badges: List<QualityBadgeSpec>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused) {
            activeScale.animateTo(
                targetValue = if (focused) 1.01f else 1f,
                animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing)
            )
        }
    }
    // Borderless frosted rows, pure ivory highlight when focused
    val bg = if (focused) VibesColors.FocusBorder else VibesColors.ControlIdleSubtle
    val titleColor = if (focused) VibesColors.Obsidian else VibesColors.TextPrimary
    val subColor = if (focused) VibesColors.TextOnFocusSecondary else VibesColors.TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .then(
                if (activeScale != null) {
                    Modifier.graphicsLayer {
                        val s = activeScale.value
                        scaleX = s
                        scaleY = s
                    }
                } else {
                    Modifier
                }
            )
            .background(bg, RoundedCornerShape(10.dp))
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    if (scaleAnim == null) scaleAnim = Animatable(1f)
                } else {
                    centerDownReceived = false
                }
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = subColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (badges.isNotEmpty()) {
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                badges.forEach { badge ->
                    Box(
                        modifier = Modifier
                            .background(if (focused) badge.bgFocused else badge.bgUnfocused, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badge.label,
                            color = if (focused) badge.fgFocused else badge.fgUnfocused,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.opticalButtonText()
                        )
                    }
                }
            }
        }
    }
}
