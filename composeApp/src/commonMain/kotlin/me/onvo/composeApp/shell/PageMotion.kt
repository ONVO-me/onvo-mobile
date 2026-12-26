package me.onvo.composeApp.shell

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.scene.Scene

/**
 * How pages follow each other. A pushed page comes a short way from the end of the line and goes
 * back there. Tabs lie beside each other in no order, so they only fade.
 */
internal class PageMotion(
    private val reduceMotion: Boolean,
    isRtl: Boolean,
) {
    private val end = if (isRtl) -1 else 1

    fun push(scope: AnimatedContentTransitionScope<Scene<PageItem>>): ContentTransform = with(scope) {
        if (isPlain()) return fade()
        (slideInHorizontally(slide) { end * it / 6 } + fadeIn(tween(180, delayMillis = 30)))
            .togetherWith(slideOutHorizontally(slide) { -end * it / 14 } + fadeOut(tween(140)))
    }

    fun pop(scope: AnimatedContentTransitionScope<Scene<PageItem>>): ContentTransform = with(scope) {
        if (isPlain()) return fade()
        (slideInHorizontally(slide) { -end * it / 14 } + fadeIn(tween(180)))
            .togetherWith(slideOutHorizontally(slide) { end * it / 6 } + fadeOut(tween(160)))
            .behind()
    }

    /** Follows the finger: the page shrinks towards the side the gesture came from, and the last one waits behind it. */
    fun predictivePop(
        scope: AnimatedContentTransitionScope<Scene<PageItem>>,
        edge: Int,
    ): ContentTransform = with(scope) {
        if (reduceMotion) return fade()
        val away = if (edge == RIGHT_EDGE) -1 else 1
        (scaleIn(tween(MOVE), initialScale = 0.96f) + fadeIn(tween(MOVE / 2), initialAlpha = 0.6f))
            .togetherWith(
                scaleOut(tween(MOVE), targetScale = 0.86f) +
                    slideOutHorizontally(slide) { away * it / 12 } +
                    fadeOut(tween(MOVE / 3, delayMillis = MOVE * 2 / 3)),
            ).behind()
    }

    private fun AnimatedContentTransitionScope<Scene<PageItem>>.isPlain() = reduceMotion || initialState.tab != targetState.tab

    private fun fade() =
        ContentTransform(fadeIn(tween(160)) as EnterTransition, fadeOut(tween(120)) as ExitTransition, sizeTransform = null)

    /** The page that comes back lies under the one that leaves. */
    private fun ContentTransform.behind() = apply { targetContentZIndex = -1f }

    private val Scene<PageItem>.tab: String
        get() =
            entries
                .last()
                .contentKey
                .toString()
                .substringBefore('/')

    private companion object {
        const val MOVE = 300
        const val RIGHT_EDGE = 1
        val slide = tween<IntOffset>(MOVE, easing = FastOutSlowInEasing)
    }
}
