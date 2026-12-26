package me.onvo.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Boxes for a one-time code. One field lies behind all of them, so that the code from a message,
 * pasting, deleting and TalkBack work like in any other field. It opens the keyboard when it
 * appears. [onComplete] runs once for every code that reaches the full length.
 */
@Composable
fun CodeField(
    code: String,
    onCodeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
    error: String? = null,
    enabled: Boolean = true,
    focusesOnAppear: Boolean = true,
    onComplete: (String) -> Unit = {},
) {
    val haptics = rememberHaptics()
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val isFocused by source.collectIsFocusedAsState()
    val field = rememberFieldText(code)
    // Turning the phone must not send the same code again.
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    val complete by rememberUpdatedState(onComplete)
    val label = tr("ui.code.label", "count" to length)
    if (focusesOnAppear) LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(code) {
        when {
            code.length < length -> submitted = null
            code != submitted -> {
                submitted = code
                complete(code)
            }
        }
    }
    LaunchedEffect(error) { if (error != null) haptics.failure() }
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.6f), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
        // Digits run left to right in Arabic too.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicTextField(
                value = field.value,
                onValueChange = { next ->
                    val digits = codeDigits(next.text, length)
                    field.type(TextFieldValue(digits, TextRange(digits.length)))?.let(onCodeChange)
                },
                modifier =
                    Modifier.focusRequester(focus).shaking(error).semantics {
                        contentDescription = label
                        contentType = ContentType.SmsOtpCode
                        if (error != null) error(error)
                    },
                enabled = enabled,
                textStyle = TextStyle(color = Color.Transparent),
                cursorBrush = SolidColor(Color.Transparent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                singleLine = true,
                interactionSource = source,
            ) { inner ->
                Box(contentAlignment = Alignment.Center) {
                    // The real text is there for the system and not for the eye.
                    Box(Modifier.size(1.dp).alpha(0f)) { inner() }
                    CodeBoxes(field.value.text, length, isFocused, error != null)
                }
            }
        }
        AnimatedVisibility(error != null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            // Keeps the words while they fade out.
            var words by remember { mutableStateOf(error.orEmpty()) }
            if (error != null) words = error
            Hint(words, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, OnvoIcon.Alert, HintTone.Danger)
        }
    }
}

/** The digits of any script as 0 to 9. A pasted "123 456" or "G-123456" keeps its digits. */
internal fun codeDigits(
    text: String,
    length: Int,
): String = text.mapNotNull { it.digitToIntOrNull() }.take(length).joinToString("")

@Composable
private fun CodeBoxes(
    code: String,
    length: Int,
    isFocused: Boolean,
    hasError: Boolean,
) = CappedText(1.5f) {
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for (index in 0 until length) {
            val isCurrent = isFocused && index == code.length.coerceAtMost(length - 1)
            CodeBox(code.getOrNull(index), isCurrent, hasError, Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun CodeBox(
    digit: Char?,
    isCurrent: Boolean,
    hasError: Boolean,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    val wanted =
        when {
            hasError -> colors.danger
            isCurrent -> colors.ring
            else -> Color.Transparent
        }
    val outline by animateColorAsState(wanted, motion.fade())
    Box(
        modifier
            .widthIn(max = 54.dp)
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(OnvoShape.lg)
            .background(colors.fill)
            .border(1.5.dp, outline, OnvoShape.lg),
        Alignment.Center,
    ) {
        if (digit == null && isCurrent) Caret()
        AnimatedVisibility(digit != null, enter = motion.appear, exit = motion.disappear) {
            var shown by remember { mutableStateOf(digit) }
            if (digit != null) shown = digit
            Label(shown?.toString().orEmpty(), style = OnvoTheme.type.title.tabular(), color = colors.text)
        }
    }
}

@Composable
private fun Caret() {
    val bar = Modifier.size(2.dp, 24.dp)
    val color = OnvoTheme.colors.accent
    if (OnvoTheme.motion.isReduced) {
        Box(bar.background(color))
        return
    }
    val blink =
        rememberInfiniteTransition().animateFloat(
            1f,
            1f,
            infiniteRepeatable(
                keyframes {
                    durationMillis = 1100
                    1f at 0 using LinearEasing
                    1f at 480
                    0f at 600
                    0f at 980
                },
                RepeatMode.Restart,
            ),
        )
    Box(bar.graphicsLayer { alpha = blink.value }.background(color))
}

/** Shakes once whenever a new error arrives. */
@Composable
private fun Modifier.shaking(error: String?): Modifier {
    val offset = remember { Animatable(0f) }
    val isReduced = OnvoTheme.motion.isReduced
    LaunchedEffect(error) {
        if (error == null || isReduced) return@LaunchedEffect
        offset.animateTo(
            0f,
            keyframes {
                durationMillis = 390
                -9f at 70
                8f at 150
                -5f at 230
                3f at 310
            },
        )
    }
    return offset {
        IntOffset(
            offset.value.dp
                .toPx()
                .roundToInt(),
            0,
        )
    }
}
