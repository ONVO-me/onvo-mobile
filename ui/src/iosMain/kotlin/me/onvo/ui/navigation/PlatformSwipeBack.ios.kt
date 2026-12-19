package me.onvo.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Interactive leading-edge swipe-back gesture for iOS, matching UIKit's
 * `interactivePopGestureRecognizer`. Only activates when the gesture begins inside the 28 dp
 * leading edge (left in LTR, right in RTL), so inner horizontal carousels and story swipes are
 * never intercepted.
 */
@Composable
actual fun Modifier.platformEdgeSwipeBack(
    enabled: Boolean,
    onSwipeBack: () -> Unit,
): Modifier {
    if (!enabled) return this
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnSwipeBack by rememberUpdatedState(onSwipeBack)
    val scope = rememberCoroutineScope()
    val settleOffset = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragTranslation by remember { mutableFloatStateOf(0f) }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }

    val edgeStripPx = with(density) { 28.dp.toPx() }
    val minCommitPx = with(density) { 96.dp.toPx() }
    val flickMinDistancePx = with(density) { 48.dp.toPx() }
    val flickStepPx = with(density) { 12.dp.toPx() }
    val touchSlopPx = with(density) { 8.dp.toPx() }

    return this
        .onSizeChanged { containerWidthPx = it.width.toFloat() }
        .pointerInput(isRtl, containerWidthPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val inEdge =
                    if (isRtl) {
                        containerWidthPx > 0f && down.position.x >= containerWidthPx - edgeStripPx
                    } else {
                        down.position.x <= edgeStripPx
                    }
                if (!inEdge) return@awaitEachGesture

                var totalBackPx = 0f
                var lastBackDelta = 0f
                var activated = false

                val completed =
                    horizontalDrag(down.id) { change ->
                        val dx = change.positionChange().x
                        val backDelta = if (isRtl) -dx else dx
                        totalBackPx = (totalBackPx + backDelta).coerceAtLeast(0f)
                        lastBackDelta = backDelta
                        if (!activated && totalBackPx > touchSlopPx) {
                            activated = true
                            isDragging = true
                        }
                        if (activated) {
                            change.consume()
                            dragTranslation = if (isRtl) -totalBackPx else totalBackPx
                        }
                    }

                if (!activated) return@awaitEachGesture

                val threshold = maxOf(minCommitPx, containerWidthPx * 0.30f)
                val shouldCommit =
                    completed &&
                        (totalBackPx >= threshold || (totalBackPx >= flickMinDistancePx && lastBackDelta >= flickStepPx))

                val releaseTranslation = dragTranslation
                isDragging = false
                dragTranslation = 0f

                if (shouldCommit) {
                    scope.launch { settleOffset.snapTo(0f) }
                    currentOnSwipeBack()
                } else {
                    scope.launch {
                        settleOffset.snapTo(releaseTranslation)
                        settleOffset.animateTo(0f, spring())
                    }
                }
            }
        }
        .graphicsLayer {
            translationX = if (isDragging) dragTranslation else settleOffset.value
        }
}
