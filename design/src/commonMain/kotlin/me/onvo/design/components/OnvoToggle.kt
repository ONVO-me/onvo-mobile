package me.onvo.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.motion.PressIndication
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme

/**
 * The ONVO switch: a lemon track with an ink knob in dark, an ink track with a white knob in
 * light. It can be tapped or slid. In a list use [ToggleRow], where the whole row answers.
 */
@Composable
fun OnvoToggle(
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val change = { value: Boolean ->
        haptics.tap()
        onChange(value)
    }
    Box(
        modifier
            .size(56.dp, OnvoSize.touch)
            .semantics { contentDescription = label }
            .toggleable(isOn, source, PressIndication(), enabled, Role.Switch, change),
        Alignment.Center,
    ) { SwitchTrack(isOn, change, source, enabled) }
}

/** The drawing alone. The row or button around it brings the tap and the words for TalkBack. */
@Composable
internal fun SwitchTrack(
    isOn: Boolean,
    onSlide: (Boolean) -> Unit,
    source: MutableInteractionSource,
    enabled: Boolean,
) {
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val position by animateFloatAsState(if (isOn) 1f else 0f, motion.control())
    val isPressed by source.collectIsPressedAsState()
    val stretch by animateFloatAsState(if (isPressed && !motion.isReduced) 1f else 0f, motion.control())
    var slid by remember { mutableFloatStateOf(0f) }
    Canvas(
        Modifier
            .size(50.dp, 30.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .draggable(
                rememberDraggableState { slid += it },
                Orientation.Horizontal,
                enabled = enabled,
                onDragStarted = { slid = 0f },
                onDragStopped = {
                    val wanted = if (isRtl) slid < 0 else slid > 0
                    if (slid != 0f && wanted != isOn) onSlide(wanted)
                },
            ),
    ) {
        val amount = position.coerceIn(0f, 1f)
        drawRoundRect(lerp(colors.switchOff, colors.accent, amount), cornerRadius = CornerRadius(size.height / 2))
        val inset = 3.dp.toPx()
        val height = size.height - inset * 2
        val width = height + 5.dp.toPx() * stretch
        val way = size.width - inset * 2 - width
        val x = inset + way * if (isRtl) 1 - position else position
        val knob = CornerRadius(height / 2)
        // The white knob of an unset switch needs an edge on its light track.
        drawRoundRect(
            Color.Black.copy(alpha = 0.12f * (1 - amount)),
            Offset(x, inset + 1.dp.toPx()),
            Size(width, height),
            knob,
        )
        drawRoundRect(lerp(Color.White, colors.onAccent, amount), Offset(x, inset), Size(width, height), knob)
    }
}

/** Darker than a field, so that the white knob stands out in light. */
private val OnvoColors.switchOff: Color get() = if (isDark) Color.White.copy(alpha = 0.24f) else Color(0xFFB4BBAA)
