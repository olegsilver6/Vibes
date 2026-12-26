package com.vibex.vibes.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

@OptIn(ExperimentalFoundationApi::class)
class TvGridScrollController(
    val verticalSpec: BringIntoViewSpec,
    val previewKeysModifier: Modifier,
    val markGridItemFocused: (Int) -> Unit,
    val pinHeaderToTop: () -> Unit
)

fun Modifier.tvVerticalScrollKeys(onAllowVerticalScroll: (Boolean) -> Unit): Modifier =
    this.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) {
            when (e.key) {
                Key.DirectionUp, Key.DirectionDown, Key.PageUp, Key.PageDown ->
                    onAllowVerticalScroll(true)
                Key.DirectionLeft, Key.DirectionRight ->
                    onAllowVerticalScroll(false)
                else -> Unit
            }
        }
        false
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberTvGridScrollController(
    gridState: LazyGridState,
    key: Any = Unit,
    centerFraction: Float = 0.50f
): TvGridScrollController {
    val state = remember(key) {
        object {
            var pinToTop = true
            var lastGridRow = -1
            var allowVerticalScroll = true
        }
    }

    val verticalSpec = rememberVerticalBringIntoViewSpec(
        centerFraction = centerFraction,
        shouldPinToTop = { state.pinToTop },
        isAtTop = { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 },
        topScrollRemainingPx = {
            if (gridState.firstVisibleItemIndex == 0) {
                gridState.firstVisibleItemScrollOffset.toFloat()
            } else {
                val avgSize = gridState.layoutInfo.visibleItemsInfo
                    .firstOrNull()?.size?.height?.takeIf { it > 0 } ?: 260
                (gridState.firstVisibleItemIndex * avgSize + gridState.firstVisibleItemScrollOffset).toFloat()
            }
        },
        allowVerticalScroll = { state.allowVerticalScroll }
    )

    return remember(gridState, verticalSpec, state) {
        TvGridScrollController(
            verticalSpec = verticalSpec,
            previewKeysModifier = Modifier.tvVerticalScrollKeys { state.allowVerticalScroll = it },
            markGridItemFocused = { gridItemIndex ->
                val row = gridState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == gridItemIndex }?.row ?: gridItemIndex
                state.pinToTop = row <= 1
                if (row != state.lastGridRow) {
                    state.lastGridRow = row
                    state.allowVerticalScroll = true
                }
            },
            pinHeaderToTop = {
                state.pinToTop = true
                state.lastGridRow = 0
                state.allowVerticalScroll = true
            }
        )
    }
}
