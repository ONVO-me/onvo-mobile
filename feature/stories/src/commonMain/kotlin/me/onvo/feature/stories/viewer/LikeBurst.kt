package me.onvo.feature.stories.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.stories.Story

/** A few hearts rise from the button when a like turns on. They take no space and no touches. */
@Composable
internal fun LikeBurst(
    story: Story,
    button: @Composable () -> Unit,
) {
    val rise = remember(story.id) { Animatable(1f) }
    var wasLiked by remember(story.id) { mutableStateOf(story.liked) }
    val isReduced = LocalReduceMotion.current
    LaunchedEffect(story.id, story.liked) {
        val turnedOn = story.liked && !wasLiked
        wasLiked = story.liked
        if (!turnedOn || isReduced) return@LaunchedEffect rise.snapTo(1f)
        rise.snapTo(0f)
        rise.animateTo(1f, tween(1_100, easing = LinearEasing))
    }
    Box(contentAlignment = Alignment.Center) {
        for (heart in hearts) {
            Icon(
                OnvoIcon.Heart,
                null,
                Modifier.graphicsLayer {
                    val t = ((rise.value - heart.delay) / (1f - heart.delay)).coerceIn(0f, 1f)
                    val eased = 1f - (1f - t) * (1f - t)
                    translationY = -heart.height.dp.toPx() * eased
                    translationX = (heart.side * eased + sin(t * 6f + heart.side) * 4f).dp.toPx()
                    scaleX = heart.size * (0.5f + 0.5f * eased)
                    scaleY = scaleX
                    rotationZ = heart.side * t * 0.6f
                    alpha = if (t <= 0f || t >= 1f) 0f else minOf(1f, (1f - t) * 2f)
                },
                isSolid = true,
                size = 24.dp,
                tint = OnvoTheme.colors.heart,
            )
        }
        button()
    }
}

private class Heart(
    val side: Float,
    val height: Int,
    val size: Float,
    val delay: Float,
)

private val hearts =
    listOf(
        Heart(-16f, 118, 0.8f, 0f),
        Heart(12f, 150, 1.05f, 0.08f),
        Heart(-4f, 196, 0.65f, 0.18f),
        Heart(24f, 104, 0.55f, 0.24f),
        Heart(-26f, 160, 0.5f, 0.3f),
    )
