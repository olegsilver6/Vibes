package com.vibex.vibes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.VibesFontFamily
import kotlinx.coroutines.delay

@Composable
fun TvDelayedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    shape: Shape = RoundedCornerShape(10.dp),
    height: Dp? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    fontSize: TextUnit = 12.5.sp,
    boxFocusRequester: FocusRequester = remember { FocusRequester() },
    upFocusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    leadingIcon: (@Composable () -> Unit)? = null
) {
    var boxFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var editingDismissed by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val inputFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val exitEditing: (Boolean) -> Unit = { dismissedByUser ->
        keyboardController?.hide()
        editingDismissed = dismissedByUser
        isEditing = false
    }

    LaunchedEffect(boxFocused, isEditing, editingDismissed) {
        if (boxFocused && !isEditing && !editingDismissed) {
            delay(850)
            isEditing = true
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            runCatching { inputFocus.requestFocus() }
            keyboardController?.show()
        } else if (editingDismissed) {
            runCatching { boxFocusRequester.requestFocus() }
        }
    }

    val highlighted = boxFocused || isEditing
    val baseModifier = modifier
        .then(if (height != null) Modifier.height(height) else Modifier.fillMaxWidth())
        .background(VibesColors.InputSurface, shape)
        .then(
            if (highlighted) Modifier.border(1.dp, VibesColors.InputFocusBorder, shape)
            else Modifier
        )
        .padding(contentPadding)

    if (!isEditing) {
        val displayText = when {
            value.isEmpty() -> placeholder
            isPassword -> "•".repeat(value.length.coerceAtMost(16))
            else -> value
        }
        val focusMod = if (upFocusRequester != null) {
            Modifier.focusProperties { up = upFocusRequester }
        } else Modifier
        Row(
            modifier = baseModifier
                .focusRequester(boxFocusRequester)
                .then(focusMod)
                .onFocusChanged {
                    boxFocused = it.isFocused
                    if (it.isFocused) {
                        onFocused()
                    } else if (!isEditing) {
                        centerDownReceived = false
                        editingDismissed = false
                    }
                }
                .onKeyEvent { e ->
                    val isCenter = e.key == Key.DirectionCenter ||
                        e.key == Key.Enter ||
                        e.key == Key.NumPadEnter
                    if (!isCenter) return@onKeyEvent false
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val fire = centerDownReceived
                            centerDownReceived = false
                            if (fire) {
                                editingDismissed = false
                                isEditing = true
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    editingDismissed = false
                    isEditing = true
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            leadingIcon?.invoke()
            Text(
                text = displayText,
                color = if (value.isEmpty()) VibesColors.TextMuted else VibesColors.TextPrimary,
                fontSize = fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        Row(
            modifier = baseModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            leadingIcon?.invoke()
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = VibesColors.TextMuted,
                        fontSize = fontSize
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    textStyle = TextStyle(
                        fontFamily = VibesFontFamily,
                        color = VibesColors.TextPrimary,
                        fontSize = fontSize,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(VibesColors.TextPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(onAny = {
                        onImeAction()
                        exitEditing(true)
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocus)
                        .onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown) {
                                when (e.key) {
                                    Key.Back, Key.Escape -> {
                                        exitEditing(true)
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        exitEditing(false)
                                        if (upFocusRequester != null) {
                                            runCatching { upFocusRequester.requestFocus() }
                                        } else {
                                            focusManager.moveFocus(FocusDirection.Up)
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        exitEditing(false)
                                        focusManager.moveFocus(FocusDirection.Down)
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                )
            }
        }
    }
}
