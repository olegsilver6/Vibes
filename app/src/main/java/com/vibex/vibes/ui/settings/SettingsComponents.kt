package com.vibex.vibes.ui.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.ui.components.FrostedGlassBlurRadius
import com.vibex.vibes.ui.components.FrostedGlassCardTint
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.components.MarkdownBlocksView
import com.vibex.vibes.ui.components.MarkdownParser
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.ScrollableFrostedModal
import com.vibex.vibes.ui.components.TvDelayedTextField
import com.vibex.vibes.ui.components.findMaxFittingLength
import com.vibex.vibes.ui.components.flatBlurGlass
import com.vibex.vibes.ui.components.isScrollableNow
import com.vibex.vibes.ui.components.snapPrefixToWordBoundary
import com.vibex.vibes.ui.components.tvClickable
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.VibesFontFamily
import com.vibex.vibes.ui.theme.opticalButtonText

@Composable
internal fun ReleaseNotesPreviewBlock(
    rawMarkdown: String,
    focusRequester: FocusRequester,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val previewStyle = remember {
        TextStyle(
            fontFamily = VibesFontFamily,
            fontSize = 12.5.sp,
            lineHeight = 20.sp
        )
    }
    val previewAnnotated = remember(rawMarkdown) {
        MarkdownParser.toPreviewAnnotatedString(
            raw = rawMarkdown,
            primaryColor = VibesColors.TextPrimary,
            bodyColor = VibesColors.TextBodySoft
        )
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(1) }
        val pillPx = with(density) { 42.sp.toPx() }
        val annotatedWithPill = remember(previewAnnotated, maxWidthPx, pillPx) {
            val fullMeasure = textMeasurer.measure(
                text = previewAnnotated,
                style = previewStyle,
                maxLines = 3,
                constraints = Constraints(maxWidth = maxWidthPx)
            )
            val fitsCompletely = !fullMeasure.hasVisualOverflow &&
                fullMeasure.lineCount <= 3 &&
                (fullMeasure.lineCount < 3 ||
                    fullMeasure.getLineRight((fullMeasure.lineCount - 1).coerceAtLeast(0)) <= maxWidthPx - pillPx - 4f)
            if (fitsCompletely) {
                buildAnnotatedString {
                    append(previewAnnotated)
                    append("  ")
                    appendInlineContent("more_pill", "[Ещё]")
                }
            } else {
                val lastIdx = (fullMeasure.lineCount - 1).coerceAtLeast(0)
                val lineEnd = fullMeasure.getLineEnd(lastIdx, visibleEnd = true)
                    .coerceIn(0, previewAnnotated.length)
                val upperBound = snapPrefixToWordBoundary(previewAnnotated.text, lineEnd, maxBacktrack = 18)
                val fittingLen = findMaxFittingLength(upperBound) { len ->
                    val candidate = buildAnnotatedString {
                        append(previewAnnotated.subSequence(0, len))
                        append("…  ")
                    }
                    val check = textMeasurer.measure(
                        text = candidate,
                        style = previewStyle,
                        maxLines = 3,
                        constraints = Constraints(maxWidth = maxWidthPx)
                    )
                    check.lineCount <= 3 &&
                        !check.hasVisualOverflow &&
                        (check.lineCount < 3 || check.getLineRight(2) <= maxWidthPx - pillPx - 4f)
                }
                val finalLen = snapPrefixToWordBoundary(previewAnnotated.text, fittingLen, maxBacktrack = 18)
                buildAnnotatedString {
                    append(previewAnnotated.subSequence(0, finalLen.coerceAtLeast(0)))
                    append("…  ")
                    appendInlineContent("more_pill", "[Ещё]")
                }
            }
        }

        val inlineContent = remember(focused) {
            mapOf(
                "more_pill" to InlineTextContent(
                    placeholder = Placeholder(
                        width = 36.sp,
                        height = 16.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                    )
                ) {
                    val pillSurface = if (focused) {
                        Modifier.background(VibesColors.FocusBorder, PillShape)
                    } else {
                        Modifier.flatBlurGlass(
                            shape = PillShape,
                            tint = GlassSurfaceTint,
                            fallbackTint = VibesColors.ControlHighlight,
                            blurRadius = 14.dp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(pillSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Ещё",
                            color = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            softWrap = false,
                            maxLines = 1,
                            modifier = Modifier.opticalButtonText()
                        )
                    }
                }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (focused) {
                        Modifier.flatBlurGlass(
                            shape = RoundedCornerShape(14.dp),
                            tint = FrostedGlassCardTint,
                            fallbackTint = FrostedGlassCardTint,
                            blurRadius = FrostedGlassBlurRadius,
                            outsetX = 12.dp,
                            outsetY = 8.dp
                        )
                    } else {
                        Modifier
                    }
                )
                .focusRequester(focusRequester)
                .tvClickable(
                    onClick = onClick,
                    onFocusChanged = { isFocused ->
                        focused = isFocused
                        if (isFocused) onFocused()
                    }
                )
        ) {
            Text(
                text = annotatedWithPill,
                inlineContent = inlineContent,
                color = if (focused) VibesColors.TextPrimary else VibesColors.TextBodySoft,
                style = previewStyle,
                maxLines = 3
            )
        }
    }
}

@Composable
internal fun ReleaseNotesDialog(
    title: String,
    subtitle: String,
    rawMarkdown: String,
    onDismiss: () -> Unit
) {
    val blocks = remember(rawMarkdown) { MarkdownParser.parseBlocks(rawMarkdown) }
    val resolvedSubtitle = if (subtitle.isNotBlank() && !title.contains(subtitle, ignoreCase = true)) {
        subtitle
    } else ""

    ScrollableFrostedModal(
        title = title,
        subtitle = resolvedSubtitle,
        maxWidth = 720.dp,
        maxHeight = 540.dp,
        showHeaderDivider = true,
        onDismiss = onDismiss
    ) { scrollState ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(end = if (scrollState.isScrollableNow) 14.dp else 0.dp)
        ) {
            MarkdownBlocksView(blocks = blocks)
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = VibesColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.width(140.dp)
        )
        Text(
            text = value,
            color = VibesColors.TextBody,
            fontSize = 12.5.sp
        )
    }
}

@Composable
internal fun SectionDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = VibesColors.DividerSubtle
    )
}

@Composable
internal fun SettingBlock(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = VibesColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, color = VibesColors.TextSubtle, fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
internal fun <T> SegmentedControlRow(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .background(VibesColors.SegmentedTrack, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (value, label) ->
            SegmentedOptionItem(
                label = label,
                selected = value == selectedValue,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
internal fun SegmentedOptionItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.025f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "segOptScale"
    )
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextTertiary
    }
    val optShape = RoundedCornerShape(8.dp)
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> VibesColors.ControlSelected
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, optShape)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { focused = it }
            )
            .padding(horizontal = 15.dp, vertical = 7.dp)
    ) {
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

@Composable
internal fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false
) {
    TvDelayedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        isPassword = isPassword
    )
}

@Composable
internal fun CategoryItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> VibesColors.ControlSelected
        else -> Color.Transparent
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextTertiary
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .tvClickable(
                onClick = onClick,
                onFocusChanged = { focused = it }
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1
        )
    }
}
