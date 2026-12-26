package me.onvo.design.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** "0:07", "12:30" or "1:02:03". */
fun mediaTime(millis: Long): String {
    val seconds = max(0, millis) / 1000
    val hours = seconds / 3600
    val rest = (seconds % 60).toString().padStart(2, '0')
    val minutes = seconds / 60 % 60
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}

/**
 * How far a sound or video is, with a bar to jump in it. Time runs from left to right in every
 * language, as on every player.
 *
 * @param levels loudness from 0 to 1. With it the bar is a waveform.
 */
@Composable
internal fun TimeBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    levels: List<Float> = emptyList(),
    showsRest: Boolean = false,
) {
    // The place under the finger. The sound jumps there when the finger leaves.
    var touched by remember { mutableStateOf<Float?>(null) }
    val duration by rememberUpdatedState(durationMs)
    val seek by rememberUpdatedState(onSeek)
    val share = touched ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shown = if (touched != null) (share * durationMs).toLong() else positionMs
    val name = tr("media.time")
    val spoken = tr("media.timeOf", "time" to mediaTime(shown), "total" to mediaTime(durationMs))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Canvas(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .semantics {
                        contentDescription = name
                        stateDescription = spoken
                        progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
                        setProgress { target ->
                            if (duration <= 0) return@setProgress false
                            seek((target.coerceIn(0f, 1f) * duration).toLong())
                            true
                        }
                    }.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            if (duration <= 0) return@awaitEachGesture
                            down.consume()

                            fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                            touched = at(down.position.x)
                            val isDone =
                                horizontalDrag(down.id) {
                                    it.consume()
                                    touched = at(it.position.x)
                                }
                            touched?.takeIf { isDone }?.let { seek((it * duration).toLong()) }
                            touched = null
                        }
                    },
            ) {
                if (levels.isEmpty()) drawBar(share, color, isTouched = touched != null) else drawWave(levels, share, color)
            }
            val time = if (showsRest && positionMs == 0L && touched == null) durationMs else shown
            Text(
                mediaTime(time),
                Modifier.clearAndSetSemantics {},
                style = OnvoTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                color = color.copy(alpha = color.alpha * 0.86f),
                maxLines = 1,
            )
        }
    }
}

private fun DrawScope.drawBar(
    share: Float,
    color: Color,
    isTouched: Boolean,
) {
    val thick = 4.dp.toPx()
    val top = (size.height - thick) / 2
    val round = CornerRadius(thick / 2)
    drawRoundRect(color.copy(alpha = color.alpha * 0.3f), Offset(0f, top), Size(size.width, thick), round)
    drawRoundRect(color, Offset(0f, top), Size(size.width * share, thick), round)
    val radius = (if (isTouched) 8.dp else 6.dp).toPx()
    drawCircle(color, radius, Offset((size.width * share).coerceIn(radius, max(radius, size.width - radius)), size.height / 2))
}

private fun DrawScope.drawWave(
    levels: List<Float>,
    share: Float,
    color: Color,
) {
    val step = 5.dp.toPx()
    val thick = 3.dp.toPx()
    val count = max(1, (size.width / step).toInt())
    val tallest = size.height * 0.56f
    for (index in 0 until count) {
        // The loudest moment of its part, so that short words do not get lost.
        val from = index * levels.size / count
        val to = max(from + 1, (index + 1) * levels.size / count).coerceAtMost(levels.size)
        val level = (from until to).maxOfOrNull { levels[it] } ?: 0f
        val height = max(thick, tallest * level.coerceIn(0f, 1f))
        val isPlayed = (index + 0.5f) / count <= share
        drawRoundRect(
            color.copy(alpha = color.alpha * if (isPlayed) 1f else 0.34f),
            Offset(index * step, (size.height - height) / 2),
            Size(thick, height),
            CornerRadius(thick / 2),
        )
    }
}
