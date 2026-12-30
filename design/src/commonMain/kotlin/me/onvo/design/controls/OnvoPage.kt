package me.onvo.design.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.max
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.LocalGlassState
import me.onvo.design.glass.glassSource
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.OnvoTheme

/**
 * A whole screen: bars of glass, and content that scrolls under them up to the edges.
 *
 * Give the padding to the list as its `contentPadding`, so that rows move under the bars. It covers the
 * bars of the page, the tab bar of the shell, the system bars and the keyboard.
 *
 * ```kotlin
 * val list = rememberLazyListState()
 * OnvoPage(topBar = { OnvoTopBar(tr("games.title"), state = rememberTopBarState(list)) }) { padding ->
 *     LazyColumn(state = list, contentPadding = padding) { … }
 * }
 * ```
 */
@Composable
fun OnvoPage(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    containerColor: Color = OnvoTheme.colors.canvas,
    content: @Composable (PaddingValues) -> Unit,
) {
    val body: @Composable (Modifier) -> Unit = { bodyModifier ->
        OnvoPageLayout(
            modifier = bodyModifier,
            topBar = topBar,
            bottomBar = bottomBar,
            containerColor = containerColor,
            content = content,
        )
    }
    // Reuse an enclosing shell GlassScene so the page's top/bottom bars and the shell's tab bar
    // share a single offscreen GlassSource layer instead of recording two nested full-screen layers.
    if (LocalGlassState.current != null) {
        body(modifier.fillMaxSize())
    } else {
        GlassScene(modifier.fillMaxSize()) { body(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun OnvoPageLayout(
    modifier: Modifier,
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    containerColor: Color,
    content: @Composable (PaddingValues) -> Unit,
) {
    val window = WindowInsets.safeDrawing
    // What the shell around the page already keeps free, such as a rail or a notice.
    var consumed by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val covered = LocalBottomInset.current
    SubcomposeLayout(modifier.onConsumedWindowInsetsChanged { consumed = it }) { constraints ->
        val insets = window.exclude(consumed).asPaddingValues(this)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val top = subcompose(PagePart.Top, topBar).map { it.measure(loose) }
        val bottom = subcompose(PagePart.Bottom, bottomBar).map { it.measure(loose) }
        val topHeight = top.maxOfOrNull { it.height } ?: 0
        val bottomHeight = bottom.maxOfOrNull { it.height } ?: 0
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val left = insets.calculateLeftPadding(layoutDirection)
        val right = insets.calculateRightPadding(layoutDirection)
        val padding =
            PaddingValues(
                start = if (isLtr) left else right,
                end = if (isLtr) right else left,
                top = if (topHeight > 0) topHeight.toDp() else insets.calculateTopPadding(),
                bottom = if (bottomHeight > 0) bottomHeight.toDp() else max(insets.calculateBottomPadding(), covered),
            )
        val page =
            subcompose(PagePart.Content) {
                Box(Modifier.fillMaxSize().glassSource().background(containerColor)) { content(padding) }
            }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            page.forEach { it.place(0, 0) }
            top.forEach { it.place(0, 0) }
            bottom.forEach { it.place(0, constraints.maxHeight - it.height) }
        }
    }
}

private enum class PagePart { Top, Bottom, Content }
