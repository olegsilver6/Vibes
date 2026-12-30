package com.vibex.vibes.ui.components

import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Unified TV D-pad + touch click/long-click modifier.
 * Always tracks [centerDownReceived] so a phantom KeyUp delivered after a focus change
 * never triggers an unintended click.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null
): Modifier = composed {
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val latestOnFocusChanged by rememberUpdatedState(onFocusChanged)
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }

    var centerDownReceived by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }

    this
        .onFocusChanged { state ->
            if (!state.isFocused) {
                centerDownReceived = false
                longPressJob?.cancel()
                longPressJob = null
                longPressTriggered = false
            }
            latestOnFocusChanged?.invoke(state.isFocused)
        }
        .onKeyEvent { e ->
            val isCenter = e.key == Key.DirectionCenter ||
                e.key == Key.Enter ||
                e.key == Key.NumPadEnter
            if (!isCenter) return@onKeyEvent false
            val longClickHandler = latestOnLongClick
            when (e.type) {
                KeyEventType.KeyDown -> {
                    if (e.nativeKeyEvent.repeatCount == 0) {
                        centerDownReceived = true
                        if (longClickHandler != null) {
                            longPressTriggered = false
                            longPressJob?.cancel()
                            longPressJob = scope.launch {
                                delay(ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L))
                                longPressTriggered = true
                                latestOnLongClick?.invoke()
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
                    if (fire) latestOnClick()
                    true
                }
                else -> false
            }
        }
        .focusable()
        .then(
            if (onLongClick != null) {
                Modifier.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { latestOnClick() },
                    onLongClick = { latestOnLongClick?.invoke() }
                )
            } else {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { latestOnClick() }
                )
            }
        )
}

/**
 * Lazy focus scale animation that allocates its [Animatable] only after the item
 * actually gains focus for the first time.
 */
fun Modifier.tvFocusScale(
    focused: Boolean,
    focusedScale: Float = 1.03f,
    animationSpec: AnimationSpec<Float> = CardScaleSpec
): Modifier = composed {
    var scaleAnim by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    if (focused && scaleAnim == null) {
        scaleAnim = Animatable(1f)
    }
    val activeScale = scaleAnim
    if (activeScale != null) {
        LaunchedEffect(focused, focusedScale) {
            activeScale.animateTo(if (focused) focusedScale else 1f, animationSpec = animationSpec)
        }
    }
    this.graphicsLayer {
        val s = scaleAnim?.value ?: 1f
        scaleX = s
        scaleY = s
    }
}
