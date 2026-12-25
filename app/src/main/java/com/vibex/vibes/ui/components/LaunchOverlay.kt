package com.vibex.vibes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vibex.vibes.domain.autoplay.LaunchState
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.util.FormatUtils

@Composable
fun LaunchOverlay(
    state: LaunchState,
    movieTitle: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is LaunchState.Idle || state is LaunchState.Ready) return

    RegisterModalBackdropBlur()

    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { cancelFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(modalDialogScrimColor()),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .width(460.dp)
                    .background(GlassSurfaceTint, RoundedCornerShape(20.dp))
                    .padding(horizontal = 32.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = movieTitle,
                color = VibesColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            when (state) {
                is LaunchState.StartingServer -> {
                    CircularProgressIndicator(
                        color = Color(0xCCFFFFFF),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Запуск встроенного TorrServer…",
                        color = VibesColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
                is LaunchState.SearchingReleases -> {
                    CircularProgressIndicator(
                        color = Color(0xCCFFFFFF),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Подбираем лучшую раздачу…",
                        color = VibesColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
                is LaunchState.ConnectingTorrent -> {
                    CircularProgressIndicator(
                        color = Color(0xCCFFFFFF),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Подключаемся к раздаче…",
                        color = VibesColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = state.title,
                        color = VibesColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                is LaunchState.Buffering -> {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        color = VibesColors.TextPrimary,
                        trackColor = Color(0x26FFFFFF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Буферизация ${(state.progress * 100).toInt()}%",
                            color = VibesColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${FormatUtils.formatSpeedMbps(state.speedMbps)} · ${state.activePeers}/${state.totalPeers} пиров",
                            color = VibesColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = state.title,
                        color = VibesColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                is LaunchState.FallbackManual -> {
                    Text(
                        text = state.reason,
                        color = VibesColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
                else -> Unit
            }

            Spacer(modifier = Modifier.height(2.dp))
            GlassActionButton(
                text = "Отмена",
                onClick = onCancel,
                modifier = Modifier.focusRequester(cancelFocus)
            )
        }
        }
    }
}
