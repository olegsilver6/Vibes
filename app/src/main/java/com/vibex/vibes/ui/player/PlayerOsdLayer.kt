package com.vibex.vibes.ui.player

import android.view.ViewConfiguration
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.vibex.vibes.domain.autoplay.EpisodePlaylistItem
import com.vibex.vibes.domain.autoplay.ManualIntroPref
import com.vibex.vibes.domain.autoplay.NextEpisodeTarget
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BufferingBadgeOverlay(
    statsFlow: StateFlow<TorrentLiveStats>,
    modifier: Modifier = Modifier
) {
    val stats by statsFlow.collectAsState()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            color = VibesColors.TextBody,
            strokeWidth = 2.dp,
            modifier = Modifier.size(36.dp)
        )
        Box(
            modifier = Modifier
                .background(VibesColors.GlassPillDark, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(
                text = "${FormatUtils.formatSpeedBytesPerSec(stats.downloadSpeedBytesPerSec)}  ·  ${stats.activePeers}/${stats.totalPeers} пиров",
                color = VibesColors.TextBody,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                softWrap = false,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun PlayerCornerPill(
    text: String,
    showOkBadge: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(GlassSurfaceTint, RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = null,
            tint = VibesColors.TextTertiary,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            color = VibesColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.opticalButtonText()
        )
        if (showOkBadge) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(VibesColors.BadgeSurfaceSubtle)
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = "OK",
                    color = VibesColors.TextTertiary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.opticalButtonText()
                )
            }
        }
    }
}

@Composable
internal fun PlayerOsdLayer(
    activeSession: PlaybackSession,
    isPlaying: Boolean,
    prevEp: EpisodePlaylistItem?,
    nextEp: NextEpisodeTarget?,
    progressFlow: StateFlow<PlaybackProgress>,
    statsFlow: StateFlow<TorrentLiveStats>,
    seekBarFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    audioBtnFocus: FocusRequester,
    subsBtnFocus: FocusRequester,
    episodesBtnFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onHideOsd: () -> Unit,
    onBumpOsd: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSubs: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onPrevEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    manualIntroDurationMs: Long? = null,
    onSkipManualIntro: () -> Unit = {},
    onClearManualIntro: () -> Unit = {}
) {
    val clockFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var clockText by remember { mutableStateOf(clockFormatter.format(Date())) }
    val topGradient = remember {
        Brush.verticalGradient(listOf(VibesColors.PlayerOverlayScrim, Color.Transparent))
    }
    val bottomGradient = remember {
        Brush.verticalGradient(listOf(Color.Transparent, VibesColors.PlayerBottomGradMid, VibesColors.PlayerBottomGradEnd))
    }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormatter.format(Date())
            delay(15_000)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Minimal top bar — NO bordered badges
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(topGradient)
                .padding(horizontal = 48.dp, vertical = 26.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = activeSession.title,
                    color = VibesColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val epCode = FormatUtils.episodeCode(activeSession.season, activeSession.episode)
                val sub = listOf(epCode, activeSession.episodeTitle).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (sub.isNotBlank()) {
                    Text(text = sub, color = VibesColors.TextSecondary, fontSize = 12.sp)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OsdLiveStatsText(statsFlow = statsFlow)
                Text(
                    text = clockText,
                    color = VibesColors.TextBody,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Airy bottom bar with ultra-thin focusable timeline (NO "Раздача" button!)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(bottomGradient)
                .padding(horizontal = 48.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OsdTimelineSection(
                progressFlow = progressFlow,
                seekBarFocus = seekBarFocus,
                playPauseFocus = playPauseFocus,
                onScrub = onScrub,
                onTogglePlay = onTogglePlay,
                onHideOsd = onHideOsd,
                onBumpOsd = onBumpOsd
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OsdIconCircle(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Пауза" else "Играть",
                        primary = true,
                        modifier = Modifier
                            .focusRequester(playPauseFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onTogglePlay
                    )
                    OsdPill(
                        icon = Icons.Rounded.Audiotrack,
                        label = "Аудио",
                        modifier = Modifier
                            .focusRequester(audioBtnFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onOpenAudio
                    )
                    OsdPill(
                        icon = Icons.Rounded.Subtitles,
                        label = "Субтитры",
                        modifier = Modifier
                            .focusRequester(subsBtnFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onOpenSubs
                    )
                    if (manualIntroDurationMs != null && manualIntroDurationMs > 0L) {
                        OsdManualIntroPill(
                            progressFlow = progressFlow,
                            manualIntroDurationMs = manualIntroDurationMs,
                            seekBarFocus = seekBarFocus,
                            onSkipManualIntro = onSkipManualIntro,
                            onClearManualIntro = onClearManualIntro
                        )
                    }
                }

                if (activeSession.playlist.isNotEmpty() || prevEp != null || nextEp != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (prevEp != null) {
                            OsdIconCircle(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "Предыдущая серия",
                                modifier = Modifier.focusProperties { up = seekBarFocus },
                                onClick = onPrevEpisode
                            )
                        }
                        if (activeSession.playlist.isNotEmpty()) {
                            OsdPill(
                                icon = Icons.AutoMirrored.Rounded.List,
                                label = "Серии",
                                modifier = Modifier
                                    .focusRequester(episodesBtnFocus)
                                    .focusProperties { up = seekBarFocus },
                                onClick = onOpenEpisodes
                            )
                        }
                        if (nextEp != null) {
                            OsdIconCircle(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "Следующая серия",
                                modifier = Modifier.focusProperties { up = seekBarFocus },
                                onClick = onNextEpisode
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OsdLiveStatsText(statsFlow: StateFlow<TorrentLiveStats>) {
    val stats by statsFlow.collectAsState()
    Text(
        text = "${FormatUtils.formatSpeedBytesPerSec(stats.downloadSpeedBytesPerSec)}  ·  ${stats.activePeers}/${stats.totalPeers} пиров",
        color = VibesColors.TextCaption,
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        softWrap = false,
        maxLines = 1
    )
}

@Composable
private fun OsdTimelineSection(
    progressFlow: StateFlow<PlaybackProgress>,
    seekBarFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onHideOsd: () -> Unit,
    onBumpOsd: () -> Unit
) {
    val prog by progressFlow.collectAsState()
    PlayerSeekBar(
        positionMs = prog.positionMs,
        durationMs = prog.durationMs,
        bufferedMs = prog.bufferedMs,
        focusRequester = seekBarFocus,
        downFocusRequester = playPauseFocus,
        onScrub = onScrub,
        onTogglePlay = onTogglePlay,
        onMoveUp = onHideOsd,
        onMoveDown = {
            onBumpOsd()
            runCatching { playPauseFocus.requestFocus() }
        }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = FormatUtils.formatDurationMs(prog.positionMs),
            color = VibesColors.TextBody,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        val remaining = (prog.durationMs - prog.positionMs).coerceAtLeast(0L)
        Text(
            text = "−${FormatUtils.formatDurationMs(remaining)}  /  ${FormatUtils.formatDurationMs(prog.durationMs)}",
            color = VibesColors.TextCaption,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun OsdManualIntroPill(
    progressFlow: StateFlow<PlaybackProgress>,
    manualIntroDurationMs: Long,
    seekBarFocus: FocusRequester,
    onSkipManualIntro: () -> Unit,
    onClearManualIntro: () -> Unit
) {
    val prog by progressFlow.collectAsState()
    if (prog.positionMs < ManualIntroPref.OSD_BUTTON_WINDOW_MS) {
        OsdPill(
            icon = Icons.Rounded.SkipNext,
            label = "Пропустить +${FormatUtils.formatDurationMs(manualIntroDurationMs)}",
            modifier = Modifier.focusProperties { up = seekBarFocus },
            onClick = onSkipManualIntro,
            onLongClick = onClearManualIntro
        )
    }
}

@Composable
private fun OsdIconCircle(
    icon: ImageVector,
    contentDescription: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.07f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "osdCircleScale"
    )
    val fg = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis
    val bg = when {
        focused -> VibesColors.FocusBorder
        primary -> VibesColors.ControlHighlight
        else -> VibesColors.ControlMedium
    }

    Box(
        modifier = modifier
            .size(38.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, CircleShape)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) centerDownReceived = false
            }
            .onPreviewKeyEvent { e ->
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
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun OsdPill(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "osdPillScale"
    )
    val fg = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis
    val pillShape = RoundedCornerShape(50)
    val bg = when {
        focused -> VibesColors.FocusBorder
        primary -> VibesColors.ControlHighlight
        else -> VibesColors.ControlMedium
    }

    Row(
        modifier = modifier
            .height(36.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, pillShape)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    centerDownReceived = false
                    longPressJob?.cancel()
                    longPressJob = null
                    longPressTriggered = false
                }
            }
            .onPreviewKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) {
                            centerDownReceived = true
                            if (onLongClick != null) {
                                longPressTriggered = false
                                longPressJob?.cancel()
                                longPressJob = scope.launch {
                                    delay(ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L))
                                    longPressTriggered = true
                                    onLongClick()
                                }
                            }
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        longPressJob?.cancel()
                        longPressJob = null
                        val fire = centerDownReceived && !longPressTriggered
                        centerDownReceived = false
                        longPressTriggered = false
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
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(15.dp))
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
