package me.onvo.feature.auth.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.ceil
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.auth.resources.Res
import me.onvo.feature.auth.resources.welcome_bridge
import me.onvo.feature.auth.resources.welcome_castle
import me.onvo.feature.auth.resources.welcome_island
import me.onvo.feature.auth.resources.welcome_lighthouse
import me.onvo.feature.auth.resources.welcome_ramen
import me.onvo.feature.auth.resources.welcome_runner
import me.onvo.feature.auth.resources.welcome_ship
import me.onvo.feature.auth.resources.welcome_street
import me.onvo.feature.auth.resources.welcome_torii
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val columns = listOf(
    listOf(Res.drawable.welcome_ship, Res.drawable.welcome_street, Res.drawable.welcome_castle),
    listOf(Res.drawable.welcome_runner, Res.drawable.welcome_ramen, Res.drawable.welcome_island),
    listOf(Res.drawable.welcome_torii, Res.drawable.welcome_lighthouse, Res.drawable.welcome_bridge),
)

private val Gap = 12.dp

/** The height of a scene for its width. */
private const val RATIO = 1.25f

/** Slow enough to look at a scene, fast enough to feel alive. */
private val SpeedPerSecond = 9.dp

/**
 * Scenes of ONVO games in leaning columns that drift past each other. They are part of the app, so
 * the first screen looks the same without a connection. Still when the system asks for less movement.
 *
 * @param surface the color it fades into, at the edges that are named.
 */
@Composable
fun ArtWall(
    surface: Color,
    modifier: Modifier = Modifier,
    fadesBelow: Boolean = true,
    fadesAbove: Boolean = false,
) {
    // Seconds. Only the drawing reads it, so a frame moves layers and nothing else.
    var time by remember { mutableFloatStateOf(0f) }
    val isStill = LocalReduceMotion.current
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(isStill, lifecycle) {
        if (isStill) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    time += (now - last) / 1e9f
                    last = now
                }
            }
        }
    }
    BoxWithConstraints(
        modifier
            .clearAndSetSemantics {}
            .clipToBounds()
            .drawWithContent {
                drawContent()
                if (fadesBelow) drawRect(Brush.verticalGradient(*fade(surface)))
                if (fadesAbove) drawRect(Brush.verticalGradient(0f to surface, 0.22f to surface.copy(alpha = 0f)))
            },
        contentAlignment = Alignment.Center,
    ) {
        val count = (maxWidth / 170.dp).toInt().coerceIn(3, 6)
        // Leaning columns need to reach past both edges, and their corners are higher than the frame.
        val width = (maxWidth * 1.2f - Gap * (count - 1)) / count
        val height = maxHeight + maxWidth * 0.34f
        val start = (maxWidth - width * count - Gap * (count - 1)) / 2
        val top = (maxHeight - height) / 2
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -9f }) {
            for (index in 0 until count) {
                key(index) {
                    ArtColumn(
                        scenes = columns[index % columns.size],
                        width = width,
                        height = height,
                        isRising = index % 2 == 0,
                        time = { time },
                        modifier = Modifier.offset(x = start + (width + Gap) * index, y = top),
                    )
                }
            }
        }
    }
}

private fun fade(surface: Color) =
    arrayOf(
        0f to surface.copy(alpha = 0f),
        0.46f to surface.copy(alpha = 0f),
        0.66f to surface.copy(alpha = 0.34f),
        0.86f to surface.copy(alpha = 0.88f),
        1f to surface,
    )

@Composable
private fun ArtColumn(
    scenes: List<DrawableResource>,
    width: Dp,
    height: Dp,
    isRising: Boolean,
    time: () -> Float,
    modifier: Modifier,
) {
    val loop = (width * RATIO + Gap) * scenes.size
    val loops = ceil(height / loop).toInt() + 1
    Layout(
        content = {
            repeat(loops * scenes.size) { Scene(scenes[it % scenes.size], width) }
        },
        modifier = modifier.width(width).height(height).graphicsLayer {
            val progress = (time() * SpeedPerSecond.toPx() / loop.toPx() + 0.5f) % 1f
            // After one loop the column looks as it did at the start.
            translationY = loop.toPx() * if (isRising) -progress else progress - 1f
        },
    ) { measurables, constraints ->
        val scene = measurables.map { it.measure(Constraints()) }
        val step = (scene.first().height + Gap.roundToPx())
        layout(constraints.maxWidth, constraints.maxHeight) {
            scene.forEachIndexed { index, placeable -> placeable.place(0, step * index) }
        }
    }
}

@Composable
private fun Scene(
    scene: DrawableResource,
    width: Dp,
) {
    Image(
        painter = painterResource(scene),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(width, width * RATIO)
            .clip(OnvoShape.xxl)
            .border(1.dp, OnvoTheme.colors.artEdge, OnvoShape.xxl),
    )
}
