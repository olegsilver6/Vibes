package com.vibex.vibes.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.ui.theme.VibesColors
import kotlinx.coroutines.launch

@Composable
fun ScrollableFrostedModal(
    title: String = "",
    subtitle: String = "",
    maxWidth: Dp = 680.dp,
    maxHeight: Dp = 520.dp,
    showHeaderDivider: Boolean = false,
    onDismiss: () -> Unit,
    content: @Composable (ScrollState) -> Unit
) {
    val closeFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { 96.dp.toPx() }

    FrostedModalOverlay(
        onDismiss = onDismiss,
        initialFocusRequester = closeFocus
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .heightIn(max = maxHeight)
                .padding(horizontal = 32.dp)
                .frostedModalSurface(RoundedCornerShape(20.dp))
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val isRepeat = e.nativeKeyEvent.repeatCount > 0
                    val pageStepPx = (scrollState.viewportSize * 0.8f).coerceAtLeast(scrollStepPx)
                    when (e.key) {
                        Key.DirectionDown -> {
                            if (scrollState.canScrollForward) {
                                scope.launch {
                                    if (isRepeat) scrollState.scrollBy(scrollStepPx)
                                    else scrollState.animateScrollBy(scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.DirectionUp -> {
                            if (scrollState.canScrollBackward) {
                                scope.launch {
                                    if (isRepeat) scrollState.scrollBy(-scrollStepPx)
                                    else scrollState.animateScrollBy(-scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.PageDown, Key.ChannelDown -> {
                            if (scrollState.canScrollForward) {
                                scope.launch { scrollState.animateScrollBy(pageStepPx) }
                                true
                            } else false
                        }
                        Key.PageUp, Key.ChannelUp -> {
                            if (scrollState.canScrollBackward) {
                                scope.launch { scrollState.animateScrollBy(-pageStepPx) }
                                true
                            } else false
                        }
                        else -> false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (title.isNotBlank() || subtitle.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            color = VibesColors.TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showHeaderDivider) {
                    HorizontalDivider(thickness = 0.5.dp, color = VibesColors.GlassBorder)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                content(scrollState)
                VerticalScrollIndicator(scrollState = scrollState)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (scrollState.isScrollableNow) "▲▼ Прокрутка" else "",
                    color = VibesColors.TextMuted,
                    fontSize = 11.5.sp
                )
                GlassActionButton(
                    text = "Закрыть",
                    primary = true,
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeFocus)
                )
            }
        }
    }
}
