package me.onvo.ui.navigation

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import kotlinx.coroutines.delay
import me.onvo.ui.common.OnvoBackdrop
import me.onvo.ui.common.OnvoWordmark
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoSpacing

/** Canonical launch splash timing constants from iOS `RootView.swift` / `LaunchView`. */
object SplashTiming {
    const val MIN_SPLASH_MS: Long = 1600L
    const val SPINNER_DELAY_MS: Long = 1200L
    const val CROSSFADE_MS: Int = 400
}

/**
 * Holds [LaunchView] until BOTH the minimum 1.6 s splash beat has elapsed AND session bootstrap
 * ([isRestoring]) has settled, then crossfades smoothly into [content].
 */
@Composable
fun LaunchSplashGate(
    isRestoring: Boolean,
    modifier: Modifier = Modifier,
    minSplashMs: Long = SplashTiming.MIN_SPLASH_MS,
    content: @Composable () -> Unit,
) {
    var minSplashElapsed by remember { mutableStateOf(minSplashMs <= 0L) }
    LaunchedEffect(minSplashMs) {
        if (minSplashMs > 0L) {
            delay(minSplashMs)
            minSplashElapsed = true
        }
    }

    val isLaunching = isRestoring || !minSplashElapsed
    Crossfade(
        targetState = isLaunching,
        animationSpec = tween(durationMillis = SplashTiming.CROSSFADE_MS),
        modifier = modifier.fillMaxSize(),
        label = "launch_crossfade",
    ) { launching ->
        if (launching) {
            LaunchView()
        } else {
            content()
        }
    }
}

/**
 * Launch screen mirroring iOS `RootView.swift` (`LaunchView`):
 * - Shared ambient backdrop (matches Auth screen so login crossfades foreground only)
 * - Soft violet 320 dp halo blooming behind the wordmark (`0 -> 0.28` opacity, `0.7 -> 1.0` scale)
 * - Spring-in of the 56 dp ONVO wordmark (`0 -> 1.0` opacity, `0.88 -> 1.0` scale)
 * - Subtle spinner appearing only after 1.2 s for slow networks / session restore
 */
@Composable
fun LaunchView(modifier: Modifier = Modifier) {
    var revealed by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        revealed = true
        delay(SplashTiming.SPINNER_DELAY_MS)
        showProgress = true
    }

    val revealSpring = spring<Float>(dampingRatio = 0.7f, stiffness = 180f)
    val haloAlpha by animateFloatAsState(
        targetValue = if (revealed) 0.28f else 0f,
        animationSpec = revealSpring,
        label = "launch_halo_alpha",
    )
    val haloScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.7f,
        animationSpec = revealSpring,
        label = "launch_halo_scale",
    )
    val wordmarkAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = revealSpring,
        label = "launch_wordmark_alpha",
    )
    val wordmarkScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.88f,
        animationSpec = revealSpring,
        label = "launch_wordmark_scale",
    )
    val progressAlpha by animateFloatAsState(
        targetValue = if (showProgress) 0.7f else 0f,
        animationSpec = tween(durationMillis = 400),
        label = "launch_progress_alpha",
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        OnvoBackdrop(modifier = Modifier.fillMaxSize())

        Box(
            modifier =
                Modifier
                    .size(320.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                        alpha = haloAlpha
                    }
                    .blur(100.dp)
                    .background(OnvoColor.brand, CircleShape),
        )

        OnvoWordmark(
            tint = OnvoColor.label,
            modifier =
                Modifier
                    .height(56.dp)
                    .graphicsLayer {
                        scaleX = wordmarkScale
                        scaleY = wordmarkScale
                        alpha = wordmarkAlpha
                    },
        )

        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = OnvoSpacing.xxl * 2)
                    .graphicsLayer { alpha = progressAlpha },
        ) {
            AdaptiveCircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = OnvoColor.secondaryLabel,
                strokeWidth = 2.dp,
            )
        }
    }
}
