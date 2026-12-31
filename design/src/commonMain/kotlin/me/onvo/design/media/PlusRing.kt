package me.onvo.design.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import me.onvo.core.stories.RingStyle
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.sealColor
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

/**
 * Custom story ring rendered around Plus/Creator avatars and inside the `RingView` / `StoryRingCard`
 * pickers, matching iOS `PlusRing.swift`. Uses `drawWithCache` to keep all path & sweep-gradient
 * allocations off the draw loop.
 */
@Composable
fun PlusRing(
    style: RingStyle,
    mark: BadgeArtwork,
    size: Dp,
    modifier: Modifier = Modifier,
    address: String? = null,
    isSquare: Boolean = false,
    isFull: Boolean = false,
    spinOnAppear: Boolean = !isFull,
) {
    val colors = OnvoTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val tones = if (style.paint == RingStyle.Paint.Photo) rememberPhotoTones(address) else null
    val fallback = mark.sealColor(colors)
    val palette =
        remember(style.paint, tones, fallback, colors.isDark) {
            ringColors(style.paint, tones, fallback, colors.isDark)
        }

    val spin = remember(style.pattern, spinOnAppear, reduceMotion) { Animatable(if (spinOnAppear && !reduceMotion) -70f else 0f) }
    LaunchedEffect(style.pattern, spinOnAppear, reduceMotion) {
        if (spinOnAppear && !reduceMotion) {
            spin.snapTo(-70f)
            spin.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow))
        } else {
            spin.snapTo(0f)
        }
    }

    val outer = if (isFull) size else size * 1.07f
    val hole = if (isFull) size else size - storyRingInset(size) * 1.04f

    Box(
        modifier
            .size(outer)
            .then(if (spinOnAppear && !reduceMotion) Modifier.graphicsLayer { rotationZ = spin.value } else Modifier)
            .drawWithCache {
                val brush: Brush =
                    if (palette.size <= 1) {
                        SolidColor(palette.firstOrNull() ?: fallback)
                    } else {
                        Brush.sweepGradient(palette + palette.first())
                    }
                if (isFull) {
                    onDrawBehind { drawCircle(brush) }
                } else if (isSquare) {
                    val outerPx = this.size.minDimension
                    val holePx = hole.toPx().coerceIn(0f, outerPx)
                    onDrawBehind {
                        with(RingPath) {
                            drawSquareRing(style.pattern, brush, outerPx, holePx)
                        }
                    }
                } else {
                    val outerPx = this.size.minDimension
                    val holeRatio = (hole.toPx() / outerPx.coerceAtLeast(1f)).coerceIn(0.5f, 0.96f)
                    val geometry = RingPath.buildCircular(style.pattern, outerPx, holeRatio)
                    onDrawBehind {
                        with(RingPath) {
                            drawGeometry(geometry, brush)
                        }
                    }
                }
            },
    )
}

private fun ringColors(
    paint: RingStyle.Paint,
    tones: List<PhotoTone>?,
    badgeFallback: Color,
    isDark: Boolean,
): List<Color> = when (paint) {
    RingStyle.Paint.Photo -> tones?.map { it.color(isDark) }?.takeIf { it.isNotEmpty() } ?: listOf(badgeFallback)
    RingStyle.Paint.Badge -> listOf(badgeFallback)
    RingStyle.Paint.Sunset -> listOf(Color(0xFFFF9A3D), Color(0xFFFF5E62), Color(0xFFC2418F), Color(0xFFFF5E62))
    RingStyle.Paint.Candy -> listOf(Color(0xFFFF6FB5), Color(0xFFA45CFF), Color(0xFFFF6FB5), Color(0xFFFF8FA3))
    RingStyle.Paint.Ocean -> listOf(Color(0xFF1CB5E0), Color(0xFF2F6BFF), Color(0xFF17C3B2), Color(0xFF2F8CFF))
    RingStyle.Paint.Leaf -> listOf(Color(0xFF7BC242), Color(0xFF1F9D6B), Color(0xFFB9C93A), Color(0xFF2FA85A))
    RingStyle.Paint.Gold -> listOf(Color(0xFFE9B632), Color(0xFFB97A12), Color(0xFFF5CE62), Color(0xFFC98A1B))
    RingStyle.Paint.Rose -> listOf(Color(0xFFF28CA5), Color(0xFFD6486F), Color(0xFFF5A98F), Color(0xFFE0567A))
    RingStyle.Paint.Grape -> listOf(Color(0xFF7C5CFF), Color(0xFF4B2BD6), Color(0xFFA585FF), Color(0xFF5B38E0))
    RingStyle.Paint.Lava -> listOf(Color(0xFFFF3B30), Color(0xFFFF8A00), Color(0xFFB0121B), Color(0xFFFF5A1F))
    RingStyle.Paint.Rainbow ->
        listOf(Color(0xFFFF5E5E), Color(0xFFFFA62E), Color(0xFFE8CC1F), Color(0xFF3FC46F), Color(0xFF3EA6FF), Color(0xFFA66BFF))
    RingStyle.Paint.Ink ->
        if (isDark) listOf(Color(0xFFFFFFFF), Color(0xFFC9CEC2)) else listOf(Color(0xFF1B1E17), Color(0xFF4A5142))
}
