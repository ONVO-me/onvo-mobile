package me.onvo.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.onvo.design.theme.OnvoSpacing

/**
 * Full-card horizontal peeking carousel matching iOS `CardPages.swift` (used by the Link tab's
 * swipeable looks gallery and `ChatThemeView`). Neighbor cards peek in from both edges with
 * gentle scale (0.92x) and opacity (0.65) anchored toward the front card in both LTR and RTL.
 */
@Composable
fun <T, ID : Any> CardPages(
    items: List<T>,
    idOf: (T) -> ID,
    front: ID?,
    onFrontChange: (ID) -> Unit,
    ratio: Float,
    modifier: Modifier = Modifier,
    share: Float = 0.80f,
    maxHeight: Dp = 560.dp,
    onTapFront: ((T) -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    val targetIndex = items.indexOfFirst { idOf(it) == front }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = targetIndex, pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // External selection changes (e.g. thumbnail strip, AllLooks sheet, tab retap) scroll the pager.
    LaunchedEffect(front, items.size) {
        val index = items.indexOfFirst { idOf(it) == front }
        if (index >= 0 && index != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(index)
        }
    }

    // Swipe updates front ID once settled/crossed.
    LaunchedEffect(pagerState, items) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                val id = items.getOrNull(page)?.let(idOf) ?: return@collect
                if (id != front) onFrontChange(id)
            }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val safeRatio = ratio.coerceIn(0.35f, 2.5f)
        val availableHeight = minOf(maxHeight, this.maxHeight).coerceAtLeast(1.dp)
        val cardWidth = minOf(availableHeight * safeRatio, this.maxWidth * share).coerceAtLeast(1.dp)
        val cardHeight = (cardWidth / safeRatio).coerceAtMost(availableHeight)
        val horizontalPadding = ((this.maxWidth - cardWidth) / 2f).coerceAtLeast(0.dp)

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            pageSpacing = OnvoSpacing.md,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
            key = { index -> idOf(items[index]).toString() },
        ) { page ->
            val item = items[page]
            val itemId = idOf(item)
            val way = if (isRtl) -1f else 1f
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(cardWidth, cardHeight)
                            .graphicsLayer {
                                val phase =
                                    ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                        .coerceIn(-1f, 1f)
                                val dist = abs(phase)
                                val scale = 1f - dist * 0.08f
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - dist * 0.35f
                                transformOrigin = TransformOrigin(if (phase * way > 0f) 0f else 1f, 0.5f)
                            }.clickable(interactionSource = null, indication = null) {
                                if (page != pagerState.currentPage) {
                                    scope.launch { pagerState.animateScrollToPage(page) }
                                } else {
                                    onTapFront?.invoke(item)
                                }
                            },
                ) {
                    content(item)
                }
            }
        }
    }
}
