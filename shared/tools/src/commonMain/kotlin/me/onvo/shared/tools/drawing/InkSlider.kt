package me.onvo.shared.tools.drawing

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme

/**
 * Chooses a value along a line: a position in a song, the size of a brush.
 *
 * @param value read while drawing only, so a value that changes all the time costs no composition.
 * @param onChange every step of the movement.
 * @param onDone the finger left. Seek here when following every step is too much.
 * @param label what TalkBack calls it.
 * @param valueText what TalkBack says instead of a percentage.
 * @param track paints the whole line, for colors, and starts where the values start. Without it the line fills up to the value.
 */
@Composable
internal fun InkSlider(
    value: () -> Float,
    onChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    valueText: String? = null,
    enabled: Boolean = true,
    track: Brush? = null,
    color: Color = OnvoTheme.colors.accent,
) {
    val colors = OnvoTheme.colors
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var isHeld by remember { mutableStateOf(false) }
    val thumb by animateDpAsState(if (isHeld) 26.dp else 20.dp, OnvoMotion.control(), label = "thumb")
    val length = range.endInclusive - range.start

    fun step(by: Float) {
        change((value() + by * length).coerceIn(range))
        done()
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(OnvoSize.touch)
            .alpha(if (enabled) 1f else 0.42f)
            .semantics {
                contentDescription = label
                valueText?.let { stateDescription = it }
                progressBarRangeInfo = ProgressBarRangeInfo(value().coerceIn(range), range)
                if (enabled) {
                    setProgress { target ->
                        change(target.coerceIn(range))
                        done()
                        true
                    }
                } else {
                    disabled()
                }
            }.onKeyEvent { event ->
                val direction =
                    when (event.key) {
                        Key.DirectionRight -> if (isRtl) -1 else 1
                        Key.DirectionLeft -> if (isRtl) 1 else -1
                        else -> 0
                    }
                if (direction != 0 && enabled && event.type == KeyEventType.KeyDown) step(direction * 0.05f)
                direction != 0
            }.focusable(enabled)
            .pointerInput(enabled, range, isRtl) {
                if (!enabled) return@pointerInput
                val inset = 13.dp.toPx()

                fun moveTo(x: Float) {
                    val part = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                    change(range.start + (if (isRtl) 1 - part else part) * length)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // A finger that scrolls the page up or down must not move the value.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() }
                    if (drag != null) {
                        isHeld = true
                        moveTo(drag.position.x)
                        horizontalDrag(drag.id) { event ->
                            event.consume()
                            moveTo(event.position.x)
                        }
                        isHeld = false
                        done()
                    } else if (currentEvent.changes.any { it.id == down.id && !it.pressed && !it.isConsumed }) {
                        moveTo(down.position.x)
                        done()
                    }
                }
            },
    ) {
        val inset = 13.dp.toPx()
        val line = (if (track == null) 5.dp else 12.dp).toPx()
        val part = ((value().coerceIn(range) - range.start) / length).coerceIn(0f, 1f)
        val x = inset + (size.width - 2 * inset) * (if (isRtl) 1 - part else part)
        val top = center.y - line / 2
        val corner = CornerRadius(line / 2)
        if (track != null) {
            scale(if (isRtl) -1f else 1f, 1f) { drawRoundRect(track, Offset(0f, top), Size(size.width, line), corner) }
            drawRoundRect(colors.artEdge, Offset(0f, top), Size(size.width, line), corner)
        } else {
            drawRoundRect(colors.fillPressed, Offset(0f, top), Size(size.width, line), corner)
            val start = if (isRtl) x else 0f
            drawRoundRect(color, Offset(start, top), Size(if (isRtl) size.width - x else x, line), corner)
        }
        val radius = thumb.toPx() / 2
        drawCircle(Color.Black.copy(alpha = 0.18f), radius + 1.dp.toPx(), Offset(x, center.y + 1.dp.toPx()))
        drawCircle(Color.White, radius, Offset(x, center.y))
    }
}
