package me.onvo.feature.player.launch

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

private const val RUNNER = 0.36f

/** A thin lemon line. It fills with the download and runs through while the game starts. */
@Composable
internal fun LaunchProgress(
    value: Double?,
    modifier: Modifier = Modifier,
) {
    val lemon = OnvoTheme.colors.action
    val isReduced = LocalReduceMotion.current
    val isMirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val filled = animateFloatAsState(value?.toFloat()?.coerceIn(0f, 1f) ?: 0f, tween(250, easing = LinearOutSlowInEasing))
    val run = if (value == null && !isReduced) runner() else remember { mutableFloatStateOf(0f) }
    Spacer(
        modifier.height(3.dp).clip(OnvoShape.pill).drawBehind {
            drawRect(Color.White.copy(alpha = 0.14f))

            fun line(
                start: Float,
                width: Float,
                alpha: Float = 1f,
            ) {
                val left = if (isMirrored) size.width - start - width else start
                drawRoundRect(lemon, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height), alpha = alpha)
            }
            when {
                value != null -> line(0f, (size.width * filled.value).coerceAtLeast(size.height))
                isReduced -> line(0f, size.width, alpha = 0.6f)
                else -> line(size.width * (run.value * (1 + RUNNER) - RUNNER), size.width * RUNNER)
            }
        },
    )
}

@Composable
private fun runner(): State<Float> = rememberInfiniteTransition().animateFloat(
    0f,
    1f,
    infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Restart),
)
