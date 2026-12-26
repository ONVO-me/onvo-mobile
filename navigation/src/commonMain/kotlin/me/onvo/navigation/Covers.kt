package me.onvo.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape

/**
 * What lets a cover grow into the page it opens. The shell provides it to every page. It is null
 * in previews, in sheets and when the system asks for less movement.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Immutable
class PageTransition(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    /** The tapped cover this page grew out of, see [Navigator.open]. */
    val cover: String?,
)

val LocalPageTransition = staticCompositionLocalOf<PageTransition?> { null }

/**
 * Marks a cover as the start of the movement. The same game can be on screen several times, so
 * the [name] tells the place too, such as "featured/mosslight". Pass the same name to
 * [Navigator.open]. Put it before `clip` and give it the same [shape].
 */
@Composable
fun Modifier.coverSource(
    name: String?,
    shape: Shape = RectangleShape,
): Modifier = grows(name, shape)

/** The other end, on the page that was opened. */
@Composable
fun Modifier.coverDestination(shape: Shape = RectangleShape): Modifier = grows(LocalPageTransition.current?.cover, shape)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.grows(
    name: String?,
    shape: Shape,
): Modifier {
    val page = LocalPageTransition.current ?: return this
    if (name == null) return this
    return with(page.shared) {
        this@grows.sharedElement(
            sharedContentState = rememberSharedContentState("cover/$name"),
            animatedVisibilityScope = page.visibility,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.9f, stiffness = 380f, visibilityThreshold = Rect(1f, 1f, 1f, 1f)) },
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
