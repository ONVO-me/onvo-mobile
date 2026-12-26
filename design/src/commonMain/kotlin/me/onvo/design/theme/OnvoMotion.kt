package me.onvo.design.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/** True when the system asks for less movement. Springs then become short fades. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * The springs of the app. Movement explains a change; it never makes anybody wait.
 * Composables use `OnvoTheme.motion`, which has the same names and follows the system's wish
 * for less movement.
 */
object OnvoMotion {
    /** Taps, toggles and selection. */
    fun <T> control(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 520f)

    /** Cards, sections and anything that changes place. */
    fun <T> layout(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 260f)

    /** The small overshoot when a like or save turns on. */
    fun <T> pop(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.52f, stiffness = 386f)

    /** What replaces a spring when the system asks for less movement. */
    fun <T> fade(): FiniteAnimationSpec<T> = tween(durationMillis = 200)
}

/** [OnvoMotion] for the current system settings. With [isReduced] things fade and stay in place. */
@Immutable
class OnvoMotionScheme internal constructor(
    val isReduced: Boolean,
) {
    fun <T> control(): FiniteAnimationSpec<T> = if (isReduced) OnvoMotion.fade() else OnvoMotion.control()

    fun <T> layout(): FiniteAnimationSpec<T> = if (isReduced) OnvoMotion.fade() else OnvoMotion.layout()

    fun <T> pop(): FiniteAnimationSpec<T> = if (isReduced) OnvoMotion.fade() else OnvoMotion.pop()

    fun <T> fade(): FiniteAnimationSpec<T> = OnvoMotion.fade()

    /** Something small appears in place: a badge, a button, a mark. */
    val appear: EnterTransition =
        if (isReduced) fadeIn(fade()) else fadeIn(control()) + scaleIn(control(), initialScale = 0.86f)

    val disappear: ExitTransition =
        if (isReduced) fadeOut(fade()) else fadeOut(control()) + scaleOut(control(), targetScale = 0.86f)

    /** Content rises into place: a loaded page after its skeleton, a new section. */
    val rise: EnterTransition =
        if (isReduced) fadeIn(fade()) else fadeIn(layout()) + slideInVertically(layout()) { minOf(it / 6, 48) }

    val sink: ExitTransition =
        if (isReduced) fadeOut(fade()) else fadeOut(control()) + slideOutVertically(control()) { minOf(it / 6, 48) }

    /** A part of a page opens and pushes the rest down. */
    val unfold: EnterTransition =
        if (isReduced) fadeIn(fade()) else fadeIn(layout()) + expandVertically(layout())

    val fold: ExitTransition =
        if (isReduced) fadeOut(fade()) else fadeOut(control()) + shrinkVertically(control())

    /** One content replaces another in the same place. For `AnimatedContent`. */
    fun swap(): ContentTransform = fadeIn(fade()) togetherWith fadeOut(tween(120))
}
