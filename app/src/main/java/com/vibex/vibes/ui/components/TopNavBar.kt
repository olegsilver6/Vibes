package com.vibex.vibes.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vibex.vibes.R
import com.vibex.vibes.torrserver.TorrServerState
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import kotlinx.coroutines.flow.StateFlow

enum class TopTab(val label: String) {
    HISTORY("История"),
    HOME("Главная"),
    MOVIES("Фильмы"),
    SERIES("Сериалы"),
    LIBRARY("Избранное"),
    SEARCH("Поиск"),
    SETTINGS("Настройки")
}

private val CENTER_TABS = listOf(
    TopTab.HOME,
    TopTab.MOVIES,
    TopTab.SERIES,
    TopTab.LIBRARY,
    TopTab.SEARCH
)

@Composable
fun TopNavBar(
    selectedTab: TopTab,
    torrServerStateFlow: StateFlow<TorrServerState>,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onMoveDown: () -> Boolean = { false },
    onSelectTab: (TopTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val brush = Brush.verticalGradient(
                    colors = listOf(Color(0xF7000000), Color(0xB8000000), Color.Transparent)
                )
                onDrawBehind {
                    drawRect(brush)
                }
            }
            .padding(horizontal = 48.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Full-res Vibes logo wordmark with subtle warm radial glow for 3D depth on pure black
            Box(
                modifier = Modifier.drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0x30F5C563),
                                Color(0x12B45309),
                                Color.Transparent
                            ),
                            center = center,
                            radius = size.width * 0.62f
                        ),
                        radius = size.width * 0.62f,
                        center = center
                    )
                },
                contentAlignment = Alignment.Center
            ) {
                val logoBitmap = ImageBitmap.imageResource(id = R.drawable.brand_logo)
                Image(
                    bitmap = logoBitmap,
                    contentDescription = "Vibes",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.height(58.dp)
                )
            }

            // Symmetric navigation: [History icon]   [Home · Movies · Series · Favorites · Search]   [Settings icon]
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavIconCircleItem(
                    icon = Icons.Rounded.History,
                    contentDescription = TopTab.HISTORY.label,
                    selected = selectedTab == TopTab.HISTORY,
                    navFocusRequester = if (selectedTab == TopTab.HISTORY) navFocusRequester else null,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = onMoveDown,
                    onClick = { onSelectTab(TopTab.HISTORY) }
                )

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x12FFFFFF))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CENTER_TABS.forEach { tab ->
                        NavPillItem(
                            tab = tab,
                            selected = tab == selectedTab,
                            navFocusRequester = if (tab == selectedTab) navFocusRequester else null,
                            contentFocusRequester = contentFocusRequester,
                            onMoveDown = onMoveDown,
                            onClick = { onSelectTab(tab) }
                        )
                    }
                }

                NavIconCircleItem(
                    icon = Icons.Rounded.Settings,
                    contentDescription = TopTab.SETTINGS.label,
                    selected = selectedTab == TopTab.SETTINGS,
                    navFocusRequester = if (selectedTab == TopTab.SETTINGS) navFocusRequester else null,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = onMoveDown,
                    onClick = { onSelectTab(TopTab.SETTINGS) }
                )
            }

            // Whisper-subtle 5dp status dot isolated from TopNavBar/NavHost recompositions
            TorrServerStatusDot(stateFlow = torrServerStateFlow)
        }
    }
}

@Composable
private fun TorrServerStatusDot(stateFlow: StateFlow<TorrServerState>) {
    val torrServerState by stateFlow.collectAsState()
    val dotColor = when (torrServerState) {
        is TorrServerState.Running -> VibesColors.Emerald.copy(alpha = 0.85f)
        is TorrServerState.Starting -> Color(0x99FFFFFF)
        is TorrServerState.Error -> VibesColors.Danger.copy(alpha = 0.9f)
        is TorrServerState.Stopped -> Color(0x38FFFFFF)
    }
    Box(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .size(5.dp)
            .clip(CircleShape)
            .background(dotColor)
    )
}

@Composable
private fun NavIconCircleItem(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    navFocusRequester: FocusRequester?,
    contentFocusRequester: FocusRequester,
    onMoveDown: () -> Boolean = { false },
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fallbackRequester = remember { FocusRequester() }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "navIconScale"
    )
    val bgColor = when {
        focused -> VibesColors.FocusBorder
        selected -> Color(0x28FFFFFF)
        else -> Color(0x12FFFFFF)
    }
    val tint = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> Color(0x99FFFFFF)
    }

    Box(
        modifier = Modifier
            .size(34.dp)
            .focusRequester(navFocusRequester ?: fallbackRequester)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(CircleShape)
            .background(bgColor)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                when {
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown -> {
                        if (onMoveDown()) true else runCatching { contentFocusRequester.requestFocus() }.isSuccess
                    }
                    e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) -> {
                        onClick()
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
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun NavPillItem(
    tab: TopTab,
    selected: Boolean,
    navFocusRequester: FocusRequester?,
    contentFocusRequester: FocusRequester,
    onMoveDown: () -> Boolean = { false },
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fallbackRequester = remember { FocusRequester() }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "navScale"
    )
    val bgColor = when {
        focused -> VibesColors.FocusBorder
        selected -> Color(0x24FFFFFF)
        else -> Color.Transparent
    }
    val contentColor = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> Color(0x99FFFFFF)
    }

    Box(
        modifier = Modifier
            .focusRequester(navFocusRequester ?: fallbackRequester)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                when {
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown -> {
                        if (onMoveDown()) true else runCatching { contentFocusRequester.requestFocus() }.isSuccess
                    }
                    e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) -> {
                        onClick()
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
            .padding(horizontal = 15.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tab.label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}
