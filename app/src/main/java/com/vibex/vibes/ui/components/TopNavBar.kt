package com.vibex.vibes.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vibex.vibes.R
import com.vibex.vibes.data.update.UpdateReleaseInfo
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import kotlinx.coroutines.flow.StateFlow

enum class TopTab(val label: String) {
    HISTORY("История"),
    HOME("Главная"),
    MOVIES("Фильмы"),
    SERIES("Сериалы"),
    DOCUMENTARY("Документальное"),
    ANIMATION("Анимация"),
    LIBRARY("Избранное"),
    SEARCH("Поиск"),
    SETTINGS("Настройки")
}

private val NavPillShape = RoundedCornerShape(50)

private val CENTER_TABS = listOf(
    TopTab.HOME,
    TopTab.MOVIES,
    TopTab.SERIES,
    TopTab.DOCUMENTARY,
    TopTab.ANIMATION,
    TopTab.LIBRARY,
    TopTab.SEARCH
)

@Composable
fun TopNavBar(
    selectedTab: TopTab?,
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onMoveDown: () -> Boolean = { false },
    onSelectTab: (TopTab) -> Unit,
    showDocumentaryTab: Boolean = false,
    showAnimationTab: Boolean = false,
    updateBannerFlow: StateFlow<UpdateReleaseInfo?>? = null,
    onUpdateBannerFocusChanged: (Boolean) -> Unit = {},
    onClickUpdateBanner: (UpdateReleaseInfo) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val focusTab = selectedTab?.takeIf {
        (it != TopTab.DOCUMENTARY || showDocumentaryTab) &&
            (it != TopTab.ANIMATION || showAnimationTab)
    } ?: TopTab.HOME
    val extraTabCount = (if (showDocumentaryTab) 1 else 0) + (if (showAnimationTab) 1 else 0)
    val itemHorizontalPadding by animateDpAsState(
        targetValue = when (extraTabCount) {
            2 -> 10.dp
            1 -> 12.dp
            else -> 15.dp
        },
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "navItemPad"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val brush = Brush.verticalGradient(
                    0f to VibesColors.NavBarGradTop,
                    0.55f to VibesColors.NavBarGradMid,
                    1f to Color.Transparent
                )
                onDrawBehind {
                    drawRect(brush)
                }
            }
            .padding(horizontal = 48.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Full-res Vibes logo wordmark with subtle warm radial glow for 3D depth on pure black
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .drawWithCache {
                        val glowCenter = Offset(size.width * 0.5f, size.height * 0.5f)
                        val glowRadius = size.width * 0.62f
                        val glowBrush = Brush.radialGradient(
                            colors = listOf(
                                VibesColors.BrandGlowInner,
                                VibesColors.BrandGlowOuter,
                                Color.Transparent
                            ),
                            center = glowCenter,
                            radius = glowRadius
                        )
                        onDrawBehind {
                            drawCircle(
                                brush = glowBrush,
                                radius = glowRadius,
                                center = glowCenter
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val res = LocalContext.current.resources
                val logoBitmap = remember(res) { ImageBitmap.imageResource(res, R.drawable.brand_logo) }
                Image(
                    bitmap = logoBitmap,
                    contentDescription = "Vibes",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.height(58.dp)
                )
            }

            // Symmetric navigation: [History icon]   [Home · Movies · Series · Favorites · Search]   [Settings icon]
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavIconCircleItem(
                    icon = Icons.Rounded.History,
                    contentDescription = TopTab.HISTORY.label,
                    selected = selectedTab == TopTab.HISTORY,
                    navFocusRequester = if (focusTab == TopTab.HISTORY) navFocusRequester else null,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = onMoveDown,
                    onClick = { onSelectTab(TopTab.HISTORY) }
                )

                Row(
                    modifier = Modifier
                        .flatBlurGlass(
                            shape = NavPillShape,
                            tint = GlassSurfaceTint,
                            fallbackTint = VibesColors.ControlIdle,
                            blurRadius = 22.dp
                        )
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CENTER_TABS.forEach { tab ->
                        val isOptional = tab == TopTab.DOCUMENTARY || tab == TopTab.ANIMATION
                        if (isOptional) {
                            val isVisible = when (tab) {
                                TopTab.DOCUMENTARY -> showDocumentaryTab
                                TopTab.ANIMATION -> showAnimationTab
                                else -> true
                            }
                            AnimatedVisibility(
                                visible = isVisible,
                                enter = expandHorizontally(
                                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                    expandFrom = Alignment.CenterHorizontally
                                ) + fadeIn(
                                    animationSpec = tween(durationMillis = 220, delayMillis = 90, easing = FastOutSlowInEasing)
                                ),
                                exit = fadeOut(
                                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                                ) + shrinkHorizontally(
                                    animationSpec = tween(durationMillis = 280, delayMillis = 50, easing = FastOutSlowInEasing),
                                    shrinkTowards = Alignment.CenterHorizontally
                                )
                            ) {
                                NavPillItem(
                                    tab = tab,
                                    selected = tab == selectedTab,
                                    horizontalPadding = itemHorizontalPadding,
                                    navFocusRequester = if (tab == focusTab) navFocusRequester else null,
                                    contentFocusRequester = contentFocusRequester,
                                    onMoveDown = onMoveDown,
                                    onClick = { onSelectTab(tab) },
                                    modifier = Modifier.padding(horizontal = 1.dp)
                                )
                            }
                        } else {
                            NavPillItem(
                                tab = tab,
                                selected = tab == selectedTab,
                                horizontalPadding = itemHorizontalPadding,
                                navFocusRequester = if (tab == focusTab) navFocusRequester else null,
                                contentFocusRequester = contentFocusRequester,
                                onMoveDown = onMoveDown,
                                onClick = { onSelectTab(tab) },
                                modifier = Modifier.padding(horizontal = 1.dp)
                            )
                        }
                    }
                }

                NavIconCircleItem(
                    icon = Icons.Rounded.Settings,
                    contentDescription = TopTab.SETTINGS.label,
                    selected = selectedTab == TopTab.SETTINGS,
                    navFocusRequester = if (focusTab == TopTab.SETTINGS) navFocusRequester else null,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = onMoveDown,
                    onClick = { onSelectTab(TopTab.SETTINGS) }
                )
            }

            if (updateBannerFlow != null) {
                UpdateAvailablePill(
                    releaseFlow = updateBannerFlow,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = onMoveDown,
                    onFocusChanged = onUpdateBannerFocusChanged,
                    onClick = onClickUpdateBanner,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
    }
}

@Composable
private fun UpdateAvailablePill(
    releaseFlow: StateFlow<UpdateReleaseInfo?>,
    contentFocusRequester: FocusRequester,
    onMoveDown: () -> Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClick: (UpdateReleaseInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val release by releaseFlow.collectAsState()
    AnimatedVisibility(
        visible = release != null,
        enter = fadeIn(tween(durationMillis = 220)),
        exit = fadeOut(tween(durationMillis = 280)),
        modifier = modifier
    ) {
        val current = release ?: return@AnimatedVisibility
        var focused by remember { mutableStateOf(false) }
        val scaleState = animateFloatAsState(
            targetValue = if (focused) 1.04f else 1f,
            animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
            label = "updateBannerScale"
        )
        val contentColor = if (focused) VibesColors.Obsidian else VibesColors.TextPrimary
        val surfaceModifier = if (focused) {
            Modifier.background(VibesColors.FocusBorder, NavPillShape)
        } else {
            Modifier.flatBlurGlass(
                shape = NavPillShape,
                tint = GlassSurfaceTint,
                fallbackTint = VibesColors.UpdatePillFallback,
                blurRadius = 20.dp
            )
        }

        Row(
            modifier = Modifier
                .zIndex(if (focused) 2f else 0f)
                .graphicsLayer {
                    scaleX = scaleState.value
                    scaleY = scaleState.value
                }
                .then(surfaceModifier)
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusChanged(it.isFocused)
                }
                .onKeyEvent { e ->
                    when {
                        e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown -> {
                            if (onMoveDown()) true else runCatching { contentFocusRequester.requestFocus() }.isSuccess
                        }
                        e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) -> {
                            onClick(current)
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onClick(current) }
                )
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = if (focused) VibesColors.Obsidian else VibesColors.Emerald,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "v${current.version} · Обновить",
                color = contentColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                softWrap = false,
                maxLines = 1,
                modifier = Modifier.opticalButtonText()
            )
        }
    }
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
    val tint = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextSecondary
    }
    val surfaceModifier = if (focused) {
        Modifier.background(VibesColors.FocusBorder, CircleShape)
    } else {
        Modifier.flatBlurGlass(
            shape = CircleShape,
            tint = if (selected) VibesColors.ControlSelected else GlassSurfaceTint,
            fallbackTint = if (selected) VibesColors.ControlSelected else VibesColors.ControlIdle,
            blurRadius = 20.dp
        )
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
            .then(surfaceModifier)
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
    onClick: () -> Unit,
    horizontalPadding: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val fallbackRequester = remember { FocusRequester() }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "navScale"
    )
    val contentColor = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextSecondary
    }
    val surfaceModifier = when {
        focused -> Modifier.background(VibesColors.FocusBorder, NavPillShape)
        selected -> Modifier.background(VibesColors.ControlSelected, NavPillShape)
        else -> Modifier
    }

    Box(
        modifier = modifier
            .focusRequester(navFocusRequester ?: fallbackRequester)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .then(surfaceModifier)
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
            .padding(horizontal = horizontalPadding, vertical = 7.dp),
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
