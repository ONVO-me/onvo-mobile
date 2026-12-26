package me.onvo.design.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import me.onvo.core.paging.PagedState
import me.onvo.design.brand.OnvoMark
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme

/**
 * Pulling a list down loads it again. The rows stay where they are, and a small coin with the
 * ONVO mark comes down over them. The mark fills up while the finger pulls; when it is full, a
 * tick can be felt and letting go refreshes.
 *
 * [topInset] is the height of a header that lies over the list, so that the coin appears below it.
 * Set [isRefreshing] only for a refresh that somebody asked for; the first load shows skeletons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    topInset: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val haptics = rememberHaptics()
    val refreshing by rememberUpdatedState(isRefreshing)
    LaunchedEffect(state) {
        snapshotFlow { state.distanceFraction >= 1f }.distinctUntilChanged().collect { isFar ->
            if (isFar && !refreshing) haptics.select()
        }
    }
    Box(
        modifier.pullToRefresh(isRefreshing, state, enabled, PullToRefreshDefaults.PositionalThreshold, onRefresh),
    ) {
        content()
        PullCoin(state, isRefreshing, Modifier.align(Alignment.TopCenter).padding(top = topInset))
    }
}

/** For a [PagedState]: shows its refresh and waits with pulling until there are rows. */
@Composable
fun PullToRefresh(
    state: PagedState<*>,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) = PullToRefresh(state.isRefreshing, onRefresh, modifier, !state.isFirstLoad, topInset, content)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullCoin(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier,
) {
    // Off the screen it neither exists for TalkBack nor turns its wheel.
    val isShown by remember(state) { derivedStateOf { state.distanceFraction > 0f } }
    if (!isShown && !isRefreshing) return
    val colors = OnvoTheme.colors
    val label = tr("ui.pull.refreshing")
    val turn = rememberTurn(isRefreshing)
    Box(
        modifier
            .graphicsLayer {
                val pulled = state.distanceFraction.coerceIn(0f, 1.6f)
                translationY = COIN.toPx() * (pulled * 1.5f - 1.15f)
                alpha = (pulled * 2f).coerceIn(0f, 1f)
                val scale = 0.7f + 0.3f * pulled.coerceAtMost(1f)
                scaleX = scale
                scaleY = scale
            }.semantics {
                if (isRefreshing) {
                    contentDescription = label
                    liveRegion = LiveRegionMode.Polite
                }
            }.size(COIN)
            .shadow(6.dp, CircleShape)
            .background(colors.cardRaised, CircleShape)
            .border(onePixel(), colors.hairline, CircleShape)
            .drawBehind {
                if (!isRefreshing) return@drawBehind
                val inset = 3.dp.toPx()
                drawArc(
                    colors.ring,
                    startAngle = turn.value * 360f - 90f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round),
                )
            },
        Alignment.Center,
    ) {
        OnvoMark(height = 11.dp, tint = colors.fillPressed.let { if (colors.isDark) it.copy(alpha = 0.3f) else it })
        OnvoMark(
            Modifier.drawWithContent {
                // Fills from the bottom, like a glass.
                val filled = if (isRefreshing) 1f else ((state.distanceFraction - 0.25f) / 0.75f).coerceIn(0f, 1f)
                clipRect(top = size.height * (1 - filled)) { this@drawWithContent.drawContent() }
            },
            height = 11.dp,
            tint = colors.text,
        )
    }
}

@Composable
private fun rememberTurn(isTurning: Boolean): State<Float> {
    if (!isTurning || OnvoTheme.motion.isReduced) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)))
}

private val COIN = 42.dp
