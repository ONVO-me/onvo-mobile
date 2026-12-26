package me.onvo.shared.tools.voice

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The time, what the microphone hears, and the two ways to end it. */
@Composable
internal fun RecordingBar(
    elapsedMs: Long,
    levels: List<Float>,
    isRecording: Boolean,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val time = playTime(elapsedMs)
    val spoken = tr("tools.voice.recording", "time" to time)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(OnvoIcon.Trash, tr("tools.voice.discard"), onCancel)
        RecordingDot(isRecording)
        Text(
            time,
            Modifier.clearAndSetSemantics { contentDescription = spoken },
            style = OnvoTheme.type.label.copy(fontFeatureSettings = "tnum"),
        )
        LiveWave(levels, Modifier.weight(1f).height(36.dp))
        IconButton(OnvoIcon.Check, tr("tools.voice.done"), onDone, surface = IconButtonSurface.Action, enabled = isRecording)
    }
}

@Composable
private fun RecordingDot(isRecording: Boolean) {
    val danger = OnvoTheme.colors.danger
    if (!isRecording || LocalReduceMotion.current) {
        Box(Modifier.size(9.dp).background(danger, CircleShape))
        return
    }
    val alpha = rememberInfiniteTransition().animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse))
    Box(Modifier.size(9.dp).graphicsLayer { this.alpha = alpha.value }.background(danger, CircleShape))
}

/** The newest sound comes in at the end of the line, where the button is. */
@Composable
private fun LiveWave(
    levels: List<Float>,
    modifier: Modifier,
) {
    val color = OnvoTheme.colors.text
    Canvas(modifier) {
        val width = 3.dp.toPx()
        val step = width + 2.dp.toPx()
        val count = (size.width / step).toInt()
        for (place in 0 until count) {
            val level = levels.getOrNull(levels.size - 1 - place) ?: 0f
            val half = (level * size.height / 2).coerceAtLeast(width / 2) - width / 2
            val distance = width / 2 + place * step
            val x = if (layoutDirection == LayoutDirection.Rtl) distance else size.width - distance
            val alpha = if (levels.size > place) 1f else 0.25f
            drawLine(
                color.copy(alpha = color.alpha * alpha),
                Offset(x, center.y - half),
                Offset(x, center.y + half),
                width,
                StrokeCap.Round,
            )
        }
    }
}

/** "1:05". The same in every language, like on every player. */
internal fun playTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000).coerceAtLeast(0)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
