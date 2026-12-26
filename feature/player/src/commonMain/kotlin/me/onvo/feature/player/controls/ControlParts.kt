package me.onvo.feature.player.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.player.ui.PlayerGeometry

/** Less than this disappears in a white game. */
internal const val QUIET = 0.6f

/** One icon inside a group of controls. The group is the surface, so the button has none. */
@Composable
internal fun ControlButton(
    icon: OnvoIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOn: Boolean = false,
    value: String? = null,
) {
    Box(
        modifier
            .size(OnvoSize.touch)
            .pressable(onClick, scale = 0.88f, shape = CircleShape)
            .semantics {
                contentDescription = label
                selected = isOn
                if (value != null) stateDescription = value
            },
        Alignment.Center,
    ) {
        Icon(icon, null, isSolid = isOn, size = 21.dp, tint = Color.White)
    }
}

/**
 * The surface under a group of controls. Games place their interface around a fixed height, so it
 * does not grow with the text size.
 *
 * @param opacity of the surface alone, so that a live mark on it can stay bright.
 */
@Composable
internal fun Modifier.controlCapsule(opacity: Float = 1f): Modifier = height(PlayerGeometry.BAR_HEIGHT.dp)
    // Clear glass over a white game is white, and so are the icons. This stays when they fade.
    .background(Color.Black.copy(alpha = 0.45f), OnvoShape.pill)
    .glass(if (opacity < 1f) GlassVariant.Tinted(Color.Black.copy(alpha = 0.2f)) else GlassVariant.Clear, OnvoShape.pill)

/** Text over the game stops growing where the game's own interface starts. */
@Composable
internal fun WithTextUpTo(
    scale: Float,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(scale)), content)
}

/** The cover of the game as a small square. */
@Composable
internal fun PlayerThumbnail(
    game: Game?,
    title: String,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
) = CoverImage(game?.cover, title, modifier.size(size), CoverAspect.Square, radius = size * 0.28f)

/** Lies on a button and takes no touches. */
@Composable
internal fun UnreadDot(modifier: Modifier = Modifier) = Box(
    modifier
        .size(12.dp)
        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
        .border(1.5.dp, Color.Transparent, CircleShape),
    Alignment.Center,
) {
    Box(Modifier.size(9.dp).background(OnvoTheme.colors.action, CircleShape))
}

/** Fades without taking the element out of the layout or away from TalkBack. */
internal fun Modifier.fadedTo(opacity: () -> Float): Modifier = graphicsLayer { alpha = opacity() }

/** Puts something into a place of [PlayerGeometry], which counts in dp from the physical top left. */
internal fun Modifier.placedIn(frame: Rect): Modifier = layout { measurable, _ ->
    val width = frame.width.dp.roundToPx()
    val height = frame.height.dp.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(width.coerceAtLeast(0), height.coerceAtLeast(0)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}.offset { IntOffset(frame.left.dp.roundToPx(), frame.top.dp.roundToPx()) }

/** Centers something of any size on a point of [PlayerGeometry]. */
internal fun Modifier.centeredOn(
    x: () -> Float,
    y: () -> Float,
): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, placeable.height) {
        placeable.place(
            (x() * density - placeable.width / 2f).roundToInt(),
            (y() * density - placeable.height / 2f).roundToInt(),
        )
    }
}
