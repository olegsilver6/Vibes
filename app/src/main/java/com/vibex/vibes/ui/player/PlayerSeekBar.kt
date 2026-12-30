package com.vibex.vibes.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlin.math.roundToInt

@Composable
internal fun PlayerSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    focusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onScrub: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var lastScrubTime by remember { mutableLongStateOf(0L) }
    var scrubStreak by remember { mutableIntStateOf(0) }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackHeight by animateDpAsState(
        targetValue = if (focused) 5.dp else 3.dp,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "seekTrackHeight"
    )

    fun nextStepMs(): Long {
        val now = System.currentTimeMillis()
        scrubStreak = if (now - lastScrubTime < 380L) scrubStreak + 1 else 1
        lastScrubTime = now
        return when {
            scrubStreak >= 10 -> 60_000L
            scrubStreak >= 4 -> 30_000L
            else -> 10_000L
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (focused) 48.dp else 24.dp)
            .focusRequester(focusRequester)
            .focusProperties { down = downFocusRequester }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) {
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                        onTogglePlay()
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> {
                        onScrub(-nextStepMs())
                        true
                    }
                    Key.DirectionRight -> {
                        onScrub(nextStepMs())
                        true
                    }
                    Key.DirectionUp -> {
                        onMoveUp()
                        true
                    }
                    Key.DirectionDown -> {
                        onMoveDown()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.BottomStart
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumbOffsetX = (progress * widthPx).roundToInt()

        if (focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val bubbleHalfPx = 32.dp.roundToPx()
                        val clamped = (thumbOffsetX - bubbleHalfPx).coerceIn(
                            0,
                            (widthPx.toInt() - bubbleHalfPx * 2).coerceAtLeast(0)
                        )
                        IntOffset(clamped, 0)
                    }
                    .clip(RoundedCornerShape(6.dp))
                    .background(VibesColors.FocusBorder)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text(
                    text = FormatUtils.formatDurationMs(positionMs),
                    color = VibesColors.Obsidian,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    softWrap = false,
                    maxLines = 1,
                    modifier = Modifier.opticalButtonText()
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(VibesColors.SeekTrackBackground)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(buffered)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(VibesColors.TrackBuffer)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(VibesColors.TextEmphasis)
                )
            }

            if (focused) {
                Box(
                    modifier = Modifier
                        .offset {
                            val r = 6.dp.roundToPx()
                            IntOffset((thumbOffsetX - r).coerceIn(0, (widthPx.toInt() - r * 2).coerceAtLeast(0)), 0)
                        }
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(VibesColors.FocusBorder)
                )
            }
        }
    }
}
