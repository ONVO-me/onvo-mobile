package me.onvo.design.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Lights a whole placeholder and names it for TalkBack. Put it once around everything that is
 * loading, not around each shape:
 *
 *     SkeletonList(6) { SkeletonRow() }                       // already has it
 *     Row(Modifier.skeleton()) { SkeletonGameCard(…); … }     // your own arrangement
 */
@Composable
fun Modifier.skeleton(): Modifier {
    val label = tr("common.loading")
    val named = clearAndSetSemantics { contentDescription = label }
    if (OnvoTheme.motion.isReduced) return named
    // The place of the light comes from the clock, so every placeholder on the screen shimmers in step.
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withInfiniteAnimationFrameMillis { time = it } }
    return named
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val progress = time % SHIMMER_MILLIS / SHIMMER_MILLIS.toFloat()
            // From fully before the leading edge to fully past the trailing one.
            val middle = (progress * 2.4f - 0.7f).let { if (layoutDirection == LayoutDirection.Rtl) 1 - it else it } * size.width
            val reach = size.width * 0.45f
            val light =
                Brush.linearGradient(
                    0f to dimmed,
                    0.5f to Color.Black,
                    1f to dimmed,
                    start = Offset(middle - reach, 0f),
                    end = Offset(middle + reach, reach * 0.2f),
                )
            drawRect(light, blendMode = BlendMode.DstIn)
        }
}

private const val SHIMMER_MILLIS = 1700L
private val dimmed = Color.Black.copy(alpha = 0.62f)

/** Without a [width] the line fills the row. */
@Composable
fun SkeletonLine(
    modifier: Modifier = Modifier,
    width: Dp = Dp.Unspecified,
    height: Dp = 12.dp,
) {
    val limit = if (width == Dp.Unspecified) Modifier else Modifier.widthIn(max = width)
    Box(
        modifier
            .then(limit)
            .fillMaxWidth()
            .height(height)
            .background(OnvoTheme.colors.fillPressed, OnvoShape.pill),
    )
}

@Composable
fun SkeletonCircle(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) = Box(modifier.size(size).background(OnvoTheme.colors.fillPressed, CircleShape))

/** Size it from outside with `size` or `aspectRatio`. */
@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    radius: Dp = OnvoRadius.xl,
) = Box(modifier.background(OnvoTheme.colors.fillPressed, RoundedCornerShape(radius)))

/** A paragraph: full lines and a shorter last one. */
@Composable
fun SkeletonText(
    modifier: Modifier = Modifier,
    lines: Int = 2,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp)) {
        repeat((lines - 1).coerceAtLeast(0)) { SkeletonLine() }
        SkeletonLine(width = 170.dp)
    }
}

/** Repeats one placeholder and lights and announces them together. */
@Composable
fun SkeletonList(
    count: Int = 6,
    modifier: Modifier = Modifier,
    spacing: Dp = OnvoSpacing.lg,
    row: @Composable (index: Int) -> Unit,
) {
    Column(modifier.fillMaxWidth().skeleton(), Arrangement.spacedBy(spacing)) { repeat(count) { row(it) } }
}

/** A person, a conversation or a notification. An [avatar] of zero leaves the picture out. */
@Composable
fun SkeletonRow(
    modifier: Modifier = Modifier,
    avatar: Dp = 48.dp,
    margin: Dp = OnvoSpacing.page,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = margin),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        if (avatar > 0.dp) SkeletonCircle(size = avatar)
        Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
            SkeletonLine(width = 130.dp)
            SkeletonLine(width = 210.dp, height = 10.dp)
        }
    }
}

/** A game in a grid: cover, title and creator. */
@Composable
fun SkeletonGameCard(
    modifier: Modifier = Modifier,
    ratio: Float = 16f / 9,
) {
    Column(modifier, Arrangement.spacedBy(10.dp)) {
        SkeletonBox(Modifier.fillMaxWidth().aspectRatio(ratio))
        SkeletonLine(width = 110.dp)
        SkeletonLine(width = 76.dp, height = 10.dp)
    }
}

/** A post in the feed. */
@Composable
fun SkeletonPost(
    modifier: Modifier = Modifier,
    showsMedia: Boolean = false,
    margin: Dp = OnvoSpacing.page,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = margin), Arrangement.spacedBy(10.dp)) {
        SkeletonCircle(size = 40.dp)
        Column(Modifier.weight(1f).padding(top = 4.dp), Arrangement.spacedBy(OnvoSpacing.md)) {
            SkeletonLine(width = 140.dp)
            SkeletonText()
            if (showsMedia) SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9), OnvoRadius.xxl)
        }
    }
}
