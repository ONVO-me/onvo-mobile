package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.opticallyCentered
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme

/**
 * A small whole number with a button on each side. For TalkBack it is one control that moves up
 * and down like a slider.
 */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = OnvoTheme.colors
    val less = tr("ui.stepper.less")
    val more = tr("ui.stepper.more")

    fun move(by: Int): Boolean {
        val next = (value + by).coerceIn(range)
        if (next != value) onChange(next)
        return next != value
    }
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = value.toString()
            progressBarRangeInfo =
                ProgressBarRangeInfo(
                    value.toFloat(),
                    range.first.toFloat()..range.last.toFloat(),
                    (range.last - range.first - 1).coerceAtLeast(0),
                )
            if (enabled) {
                setProgress { wanted ->
                    val next = wanted.roundToInt().coerceIn(range)
                    if (next != value) onChange(next)
                    next != value
                }
                // Switch and voice control cannot slide.
                customActions = listOf(CustomAccessibilityAction(less) { move(-1) }, CustomAccessibilityAction(more) { move(1) })
            } else {
                disabled()
            }
        },
        Arrangement.spacedBy(2.dp),
        Alignment.CenterVertically,
    ) {
        StepButton(isPlus = false, enabled && value > range.first) { onChange(value - 1) }
        Box(Modifier.widthIn(min = 34.dp), Alignment.Center) {
            AnimatedCount(value, Modifier.opticallyCentered(OnvoTheme.type.headline), style = OnvoTheme.type.headline, color = colors.text)
        }
        StepButton(isPlus = true, enabled && value < range.last) { onChange(value + 1) }
    }
}

/** A row of a form with a [Stepper] at its end. */
@Composable
fun StepperRow(
    title: String,
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
) = OnvoRow(title, modifier, detail = detail, trailing = { Stepper(value, onChange, range, title, enabled = enabled) })

@Composable
private fun StepButton(
    isPlus: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .pressable(enabled = enabled, haptic = Haptic.Select, scale = 0.9f, shape = CircleShape, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .size(OnvoSize.touch),
        Alignment.Center,
    ) {
        Spacer(
            Modifier.size(34.dp).background(colors.fill, CircleShape).drawBehind {
                val length = 13.dp.toPx()
                val width = 2.dp.toPx()
                val corner = CornerRadius(width / 2)
                drawRoundRect(colors.text, Offset(center.x - length / 2, center.y - width / 2), Size(length, width), corner)
                if (isPlus) drawRoundRect(colors.text, Offset(center.x - width / 2, center.y - length / 2), Size(width, length), corner)
            },
        )
    }
}
