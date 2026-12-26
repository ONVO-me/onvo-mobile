package me.onvo.design.controls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Work without a known end, inside of a control. Pages show skeletons instead. */
@Composable
fun Spinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = LocalContentColor.current,
) {
    val turn =
        rememberInfiniteTransition(label = "spinner")
            .animateFloat(0f, 360f, infiniteRepeatable(tween(850, easing = LinearEasing)), label = "turn")
    Canvas(modifier.size(size)) {
        val stroke = this.size.minDimension * 0.12f
        val inset = stroke / 2
        val box = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(color.copy(alpha = color.alpha * 0.2f), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(stroke))
        rotate(turn.value) {
            drawArc(color, -90f, 100f, false, Offset(inset, inset), box, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}
