package me.onvo.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.theme.OnvoTheme

/**
 * A value between two ends. It fills in the reading direction, so from the right in Arabic.
 *
 * [step] rounds the value, for example 0.05, and lets every stop be felt when there are not too
 * many. Zero means any value. [valueText] is what TalkBack reads instead of a percentage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Slider(
    value: Float,
    onChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    step: Float = 0f,
    valueText: String? = null,
    enabled: Boolean = true,
    onChangeFinished: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val stops = if (step > 0) ((range.endInclusive - range.start) / step).roundToInt() else 0
    androidx.compose.material3.Slider(
        value = value.coerceIn(range),
        onValueChange = { next ->
            if (stops > 0 && next != value && (stops <= MOST_TICKS || next == range.start || next == range.endInclusive)) haptics.select()
            if (next != value) onChange(next)
        },
        modifier =
            modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA).semantics {
                contentDescription = label
                if (valueText != null) stateDescription = valueText
            },
        enabled = enabled,
        onValueChangeFinished = onChangeFinished,
        interactionSource = source,
        steps = (stops - 1).coerceAtLeast(0),
        thumb = { Thumb(source) },
        track = { Track(it) },
        valueRange = range,
    )
}

@Composable
private fun Thumb(source: MutableInteractionSource) {
    val colors = OnvoTheme.colors
    val isPressed by source.collectIsPressedAsState()
    val isDragged by source.collectIsDraggedAsState()
    val isFocused by source.collectIsFocusedAsState()
    val growth by animateFloatAsState(if (isPressed || isDragged) 1f else 0f, OnvoTheme.motion.control())
    Spacer(
        Modifier.size(24.dp).drawBehind {
            val radius = size.minDimension / 2
            if (isFocused) drawCircle(colors.ring.copy(alpha = 0.35f), radius + 6.dp.toPx())
            // White in both themes, like every knob, with an edge for the light one.
            drawCircle(Color.Black.copy(alpha = 0.16f), radius * (1 + 0.14f * growth), center + Offset(0f, 1.dp.toPx()))
            drawCircle(Color.White, radius * (1 + 0.14f * growth) - 0.5.dp.toPx())
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Track(state: SliderState) {
    val colors = OnvoTheme.colors
    Spacer(
        Modifier.fillMaxWidth().height(6.dp).drawBehind {
            val corner = CornerRadius(size.height / 2)
            val ends = state.valueRange
            val length = ends.endInclusive - ends.start
            val share = if (length > 0) ((state.value - ends.start) / length).coerceIn(0f, 1f) else 0f
            drawRoundRect(colors.fillPressed, cornerRadius = corner)
            val width = size.width * share
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(colors.accent, Offset(x, 0f), Size(width, size.height), corner)
        },
    )
}

/** More stops than this feel like a buzz. */
private const val MOST_TICKS = 24
