package me.onvo.design.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import me.onvo.design.controls.LocalIsCovered
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

enum class LivingShadeTone {
    /** The colors of the page with a little green. */
    Calm,

    /** The poster of the sign-in, pale lemon. */
    Poster,
}

private data class ShadeLight(
    val color: Color,
    val strength: Float,
    val size: Float,
    val x: Float,
    val y: Float,
    val dx: Float,
    val dy: Float,
    val speed: Float,
)

/** Soft light in the colors of ONVO that moves slowly, like the melted colors of a picture. */
@Composable
fun LivingShade(
    modifier: Modifier = Modifier,
    tone: LivingShadeTone = LivingShadeTone.Calm,
    active: Boolean = true,
) {
    val isDark = OnvoTheme.colors.isDark
    val isReduced = LocalReduceMotion.current
    val isCovered = LocalIsCovered.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val shouldAnimate = !isReduced && active && !isCovered && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val ground =
        when {
            tone == LivingShadeTone.Poster -> Color(0xFFE4F5C4)
            isDark -> Color(0xFF080B05)
            else -> Color(0xFFF4FBE6)
        }
    val lights =
        remember(tone, isDark) {
            when {
                tone == LivingShadeTone.Poster ->
                    listOf(
                        ShadeLight(Color(0xFFF8FFE9), 0.95f, 1.5f, 0.1f, 0.05f, 0.14f, 0.1f, 0.21f),
                        ShadeLight(Color(0xFFCDEB95), 0.8f, 1.7f, 1f, 0.95f, 0.14f, 0.1f, 0.17f),
                        ShadeLight(Color(0xFFDDF7D2), 0.8f, 1.1f, 0.75f, 0.2f, 0.2f, 0.1f, 0.26f),
                    )
                isDark ->
                    listOf(
                        ShadeLight(Color(0xFF2F5A12), 0.75f, 1.8f, 0.12f, 0.02f, 0.14f, 0.08f, 0.21f),
                        ShadeLight(Color(0xFF0D4A3C), 0.7f, 1.6f, 1f, 0.2f, 0.12f, 0.12f, 0.17f),
                        ShadeLight(OnvoColors.Lemon, 0.34f, 1.5f, 0.6f, -0.08f, 0.2f, 0.07f, 0.26f),
                        ShadeLight(Color(0xFFE9FFC4), 0.1f, 1.1f, 0.35f, 0.3f, 0.16f, 0.1f, 0.31f),
                    )
                else ->
                    listOf(
                        ShadeLight(OnvoColors.Lemon, 0.85f, 1.3f, 0.2f, 0.05f, 0.16f, 0.08f, 0.21f),
                        ShadeLight(Color(0xFFA9EFD3), 0.8f, 1.3f, 0.95f, 0.3f, 0.12f, 0.12f, 0.17f),
                        ShadeLight(Color(0xFFF9FFB8), 0.9f, 0.95f, 0.6f, 0.1f, 0.2f, 0.08f, 0.26f),
                        ShadeLight(Color.White, 0.8f, 0.8f, 0.35f, 0.5f, 0.16f, 0.1f, 0.31f),
                    )
            }
        }
    val phaseState =
        if (!shouldAnimate) {
            null
        } else {
            rememberInfiniteTransition(label = "livingShade").animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat() * 10f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 60_000, easing = LinearEasing), RepeatMode.Restart),
                label = "livingShadePhase",
            )
        }

    Spacer(
        modifier.drawWithCache {
            val cached =
                Array(lights.size) { index ->
                    val light = lights[index]
                    val radius = (size.width * light.size / 2f).coerceAtLeast(1f)
                    val brush =
                        Brush.radialGradient(
                            0f to light.color.copy(alpha = light.strength),
                            0.4f to light.color.copy(alpha = light.strength * 0.55f),
                            1f to light.color.copy(alpha = 0f),
                            center = Offset.Zero,
                            radius = radius,
                        )
                    radius to brush
                }
            onDrawBehind {
                val phase = phaseState?.value ?: 0f
                drawRect(ground)
                for (index in lights.indices) {
                    val light = lights[index]
                    val (radius, brush) = cached[index]
                    val angle = phase * light.speed + index * 1.7f
                    val cx = size.width * (light.x + light.dx * cos(angle))
                    val cy = size.height * (light.y + light.dy * sin(angle * 1.3f))
                    withTransform({ translate(cx, cy) }) {
                        drawCircle(brush = brush, radius = radius, center = Offset.Zero)
                    }
                }
            }
        },
    )
}
