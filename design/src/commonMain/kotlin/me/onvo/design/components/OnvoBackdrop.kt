package me.onvo.design.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin
import me.onvo.design.theme.OnvoTheme

/**
 * The background of launch and sign in, and of any page without content to show: the canvas with
 * a very soft lemon light that wanders slowly. It stands still when the system asks for that.
 */
@Composable
fun OnvoBackdrop(modifier: Modifier = Modifier) {
    val colors = OnvoTheme.colors
    val light = if (colors.isDark) Color(0xFF1A2409) else Color(0xFFEAF9CB)
    val glow = if (colors.isDark) Color(0xFF0B1005) else Color(0xFFF7FCEB)
    var time by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    if (!OnvoTheme.motion.isReduced) {
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    // The light moves less than a pixel per frame, so 20 pictures a second look the same.
                    withInfiniteAnimationFrameMillis { if (it - time >= 50) time = it }
                }
            }
        }
    }
    Spacer(
        modifier.fillMaxSize().drawBehind {
            val phase = time / 9000f
            drawRect(colors.canvas)
            val reach = maxOf(size.width, size.height * 0.6f)
            val low = Offset(size.width * (0.5f + 0.18f * cos(phase * 0.8f)), size.height * (0.30f + 0.06f * sin(phase * 1.3f)))
            drawRect(Brush.radialGradient(0f to glow, 1f to glow.copy(alpha = 0f), center = low, radius = reach * 0.8f))
            val top = Offset(size.width * (0.5f + 0.22f * sin(phase)), 0f)
            drawRect(
                Brush.radialGradient(
                    0f to light,
                    0.35f to light.copy(alpha = 0.68f),
                    0.7f to light.copy(alpha = 0.18f),
                    1f to light.copy(alpha = 0f),
                    center = top,
                    radius = reach,
                ),
            )
        },
    )
}
