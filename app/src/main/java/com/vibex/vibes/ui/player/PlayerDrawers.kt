package com.vibex.vibes.ui.player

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.vibex.vibes.ui.util.FormatUtils
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.SubtitleColor
import com.vibex.vibes.data.settings.SubtitleSize
import com.vibex.vibes.domain.autoplay.EpisodePlaylistItem
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.ui.components.GlassDrawerTint
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText

internal enum class PlayerDrawer { NONE, AUDIO, SUBTITLES, EPISODES }

@Composable
internal fun PlayerSideDrawer(
    drawer: PlayerDrawer,
    audioTracks: List<ExoTrackEntry>,
    subtitleTracks: List<ExoTrackEntry>,
    activeSession: PlaybackSession,
    settings: AppSettings,
    drawerFirstFocus: FocusRequester,
    onDismiss: () -> Unit,
    onSelectAudio: (ExoTrackEntry) -> Unit,
    onSelectSubtitle: (ExoTrackEntry?) -> Unit,
    onSubtitleSizeChange: (SubtitleSize) -> Unit,
    onSubtitleColorChange: (SubtitleColor) -> Unit,
    onSelectEpisode: (EpisodePlaylistItem) -> Unit
) {
    Column(
        modifier = Modifier
            .width(380.dp)
            .fillMaxHeight()
            .background(GlassDrawerTint)
            .padding(horizontal = 26.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = when (drawer) {
                PlayerDrawer.AUDIO -> "Аудиодорожки"
                PlayerDrawer.SUBTITLES -> "Субтитры"
                PlayerDrawer.EPISODES -> "Серии"
                PlayerDrawer.NONE -> ""
            },
            color = VibesColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )

        when (drawer) {
            PlayerDrawer.AUDIO -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(audioTracks) { idx, entry ->
                        DrawerRow(
                            title = entry.candidate.label,
                            subtitle = entry.displayMeta,
                            selected = entry.selected,
                            modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                            onMoveLeft = onDismiss,
                            onClick = { onSelectAudio(entry) }
                        )
                    }
                }
            }

            PlayerDrawer.SUBTITLES -> {
                val anySubSelected = subtitleTracks.any { it.selected }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        DrawerRow(
                            title = "Выключены",
                            subtitle = "",
                            selected = !anySubSelected,
                            modifier = Modifier.focusRequester(drawerFirstFocus),
                            onMoveLeft = onDismiss,
                            onClick = { onSelectSubtitle(null) }
                        )
                    }
                    itemsIndexed(subtitleTracks) { _, entry ->
                        DrawerRow(
                            title = entry.candidate.label,
                            subtitle = entry.displayMeta,
                            selected = entry.selected,
                            onMoveLeft = onDismiss,
                            onClick = { onSelectSubtitle(entry) }
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Размер", color = VibesColors.TextCaption, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtitleSize.entries.forEachIndexed { idx, sz ->
                            val shortLabel = when (sz) {
                                SubtitleSize.SMALL -> "S"
                                SubtitleSize.NORMAL -> "M"
                                SubtitleSize.LARGE -> "L"
                                SubtitleSize.XLARGE -> "XL"
                            }
                            MiniChip(
                                label = shortLabel,
                                selected = settings.subtitleSize == sz,
                                onMoveLeft = if (idx == 0) onDismiss else null
                            ) { onSubtitleSizeChange(sz) }
                        }
                    }
                    Text("Цвет", color = VibesColors.TextCaption, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtitleColor.entries.forEachIndexed { idx, c ->
                            MiniChip(
                                label = c.label,
                                selected = settings.subtitleColor == c,
                                onMoveLeft = if (idx == 0) onDismiss else null
                            ) { onSubtitleColorChange(c) }
                        }
                    }
                }
            }

            PlayerDrawer.EPISODES -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(activeSession.playlist, key = { _, it -> "${it.season}_${it.episode}" }) { idx, ep ->
                        val isCur = ep.season == activeSession.season && ep.episode == activeSession.episode
                        DrawerRow(
                            title = listOf(FormatUtils.episodeCode(ep.season, ep.episode), ep.title)
                                .filter { it.isNotBlank() }
                                .joinToString("  ·  "),
                            subtitle = if (isCur) "Сейчас играет" else "",
                            selected = isCur,
                            modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                            onMoveLeft = onDismiss,
                            onClick = { onSelectEpisode(ep) }
                        )
                    }
                }
            }

            PlayerDrawer.NONE -> Unit
        }
    }
}

@Composable
private fun DrawerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onMoveLeft: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.015f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "drawerRowScale"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(
                when {
                    focused -> VibesColors.FocusBorder
                    selected -> VibesColors.ControlSelected
                    else -> VibesColors.ControlRowDim
                },
                RoundedCornerShape(10.dp)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerDownReceived = false
            }
            .onPreviewKeyEvent { e ->
                if (onMoveLeft != null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0) {
                    onMoveLeft()
                    true
                } else {
                    val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (!isCenter) return@onPreviewKeyEvent false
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
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (focused) VibesColors.Obsidian else VibesColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused) VibesColors.TextOnFocusSecondary else VibesColors.TextMuted,
                    fontSize = 10.5.sp
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (focused) VibesColors.Obsidian else VibesColors.TextBody,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniChip(
    label: String,
    selected: Boolean,
    onMoveLeft: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .background(
                when {
                    focused -> VibesColors.FocusBorder
                    selected -> VibesColors.ControlSelected
                    else -> VibesColors.InputSurface
                },
                RoundedCornerShape(50)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerDownReceived = false
            }
            .onPreviewKeyEvent { e ->
                if (onMoveLeft != null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0) {
                    onMoveLeft()
                    true
                } else {
                    val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (!isCenter) return@onPreviewKeyEvent false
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
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = when {
                focused -> VibesColors.Obsidian
                selected -> VibesColors.TextPrimary
                else -> VibesColors.TextSecondary
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}
