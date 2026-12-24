package com.vibex.vibes.ui.details

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.domain.autoplay.AutoplayRanker
import com.vibex.vibes.domain.autoplay.EpisodeFileMatcher
import com.vibex.vibes.torrserver.TorrentFileStat
import com.vibex.vibes.ui.components.GlassActionButton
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
    selectedTorrent: JacRedResult?,
    files: List<TorrentFileStat>,
    isLoadingFiles: Boolean,
    errorMessage: String?,
    onSelectTorrent: (JacRedResult) -> Unit,
    onSelectFile: (TorrentFileStat) -> Unit,
    onBackToList: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(isLoading, isLoadingFiles, selectedTorrent, results.size, files.size) {
        if (!isLoading && !isLoadingFiles) {
            val hasItems = if (selectedTorrent != null) {
                EpisodeFileMatcher.videoFiles(files).isNotEmpty()
            } else {
                results.isNotEmpty()
            }
            if (hasItems) {
                runCatching { firstRowFocus.requestFocus() }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (selectedTorrent != null) onBackToList() else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xD9000000)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .fillMaxHeight(0.84f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF50A0A0A))
                    .padding(horizontal = 30.dp, vertical = 26.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (selectedTorrent == null) "Выбор раздачи" else "Выбор файла",
                            color = VibesColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = selectedTorrent?.title ?: title,
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    GlassActionButton(
                        text = if (selectedTorrent == null) "Закрыть" else "Назад",
                        onClick = { if (selectedTorrent == null) onDismiss() else onBackToList() }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(thickness = 0.5.dp, color = VibesColors.GlassBorder)
                Spacer(modifier = Modifier.height(14.dp))

                when {
                    isLoading || isLoadingFiles -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = Color(0x99FFFFFF), strokeWidth = 1.75.dp, modifier = Modifier.size(26.dp))
                                Text(
                                    text = if (isLoadingFiles) "Получение списка файлов…" else "Поиск раздач…",
                                    color = VibesColors.TextSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }

                    selectedTorrent != null -> {
                        val videoFiles = remember(files) { EpisodeFileMatcher.videoFiles(files) }
                        if (videoFiles.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = errorMessage ?: "Видеофайлы в раздаче не найдены",
                                    color = VibesColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(videoFiles, key = { _, it -> it.id }) { idx, file ->
                                    PickerRowCard(
                                        title = EpisodeFileMatcher.fileName(file.path),
                                        subtitle = FormatUtils.formatBytes(file.length),
                                        badges = emptyList(),
                                        modifier = if (idx == 0) Modifier.focusRequester(firstRowFocus) else Modifier,
                                        onClick = { onSelectFile(file) }
                                    )
                                }
                            }
                        }
                    }

                    results.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = errorMessage ?: "Раздачи не найдены",
                                color = VibesColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(results, key = { _, it -> it.uniqueKey }) { idx, item ->
                                val analyzed = remember(item) { AutoplayRanker.analyze(item) }
                                val badges = remember(analyzed) {
                                    buildList {
                                        when {
                                            analyzed.resolution >= 2160 -> add(
                                                QualityBadgeSpec(
                                                    label = "4K",
                                                    bgUnfocused = Color(0x33F59E0B),
                                                    fgUnfocused = Color(0xFFFBBF24),
                                                    bgFocused = Color(0xFFD97706),
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution >= 1080 -> add(
                                                QualityBadgeSpec(
                                                    label = "1080p",
                                                    bgUnfocused = Color(0x333B82F6),
                                                    fgUnfocused = Color(0xFF60A5FA),
                                                    bgFocused = Color(0xFF2563EB),
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution >= 720 -> add(
                                                QualityBadgeSpec(
                                                    label = "720p",
                                                    bgUnfocused = Color(0x3310B981),
                                                    fgUnfocused = Color(0xFF34D399),
                                                    bgFocused = Color(0xFF059669),
                                                    fgFocused = Color.White
                                                )
                                            )
                                            analyzed.resolution > 0 -> add(
                                                QualityBadgeSpec(
                                                    label = "SD",
                                                    bgUnfocused = Color(0x22FFFFFF),
                                                    fgUnfocused = Color(0xB3FFFFFF),
                                                    bgFocused = Color(0xFF52525B),
                                                    fgFocused = Color.White
                                                )
                                            )
                                        }
                                        val isDvTitle = analyzed.isDvOnly ||
                                            Regex("""dolby\s*vision|\bdovi\b|\bdv\b""", RegexOption.IGNORE_CASE)
                                                .containsMatchIn(item.title)
                                        if (isDvTitle) {
                                            add(
                                                QualityBadgeSpec(
                                                    label = "DV",
                                                    bgUnfocused = Color(0x33A855F7),
                                                    fgUnfocused = Color(0xFFC084FC),
                                                    bgFocused = Color(0xFF7C3AED),
                                                    fgFocused = Color.White
                                                )
                                            )
                                        } else if (analyzed.isHdr) {
                                            add(
                                                QualityBadgeSpec(
                                                    label = "HDR",
                                                    bgUnfocused = Color(0x33F97316),
                                                    fgUnfocused = Color(0xFFFB923C),
                                                    bgFocused = Color(0xFFEA580C),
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
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.01f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "pickerScale"
    )
    // Borderless frosted rows, pure ivory highlight when focused
    val bg = if (focused) VibesColors.FocusBorder else Color(0x0DFFFFFF)
    val titleColor = if (focused) VibesColors.Obsidian else VibesColors.TextPrimary
    val subColor = if (focused) Color(0xFF555555) else VibesColors.TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (focused) badge.bgFocused else badge.bgUnfocused)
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
