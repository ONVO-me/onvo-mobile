package me.onvo.design.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import me.onvo.design.glass.ScreenEdge
import me.onvo.design.glass.softEdge
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalHasWayBack
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * The top of a page, up to the edge of the screen. A large title moves away with the content and appears
 * small in the bar. The bar has no surface: its buttons float on glass, and content that comes under it
 * dissolves towards the edge of the screen. Buttons in [actions] need no surface of their own.
 *
 * Its size never changes while scrolling, so `OnvoPage` can start the content below it.
 *
 * @param isLarge first screens of a tab have a large title, pushed ones a small one.
 * @param isOverArt while a picture fills the page up to the edge of the screen. Then nothing lies between the
 * picture and the buttons, which are clear and white.
 * @param state from the list or scroll state of the page, see [rememberTopBarState].
 */
@Composable
fun OnvoTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    state: TopBarState = rememberTopBarState(),
    isLarge: Boolean = onBack == null,
    isOverArt: Boolean = false,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val density = LocalDensity.current
    var largeHeight by remember { mutableFloatStateOf(1f) }
    val isCovering by remember(state, isLarge) {
        derivedStateOf { state.scrolled > if (isLarge) largeHeight * 0.6f else 0.5f }
    }
    val showsEdge = animateFloatAsState(if (isOverArt) 0f else 1f, OnvoMotion.fade(), label = "edge")
    Box(modifier.fillMaxWidth()) {
        Column {
            Spacer(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).height(BarHeight))
            if (isLarge) {
                Text(
                    text = title,
                    style = OnvoTheme.type.largeTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .onSizeChanged { largeHeight = it.height.toFloat().coerceAtLeast(1f) }
                            .graphicsLayer {
                                translationY = -state.scrolled.coerceAtMost(largeHeight)
                                alpha = (1f - state.scrolled / (largeHeight * 0.7f)).coerceIn(0f, 1f)
                            }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = OnvoSpacing.page)
                            .padding(bottom = OnvoSpacing.sm)
                            .semantics { heading() },
                )
            }
        }
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier.matchParentSize().reachDown(EdgeRoom).softEdge(ScreenEdge.Top) {
                    // Behind a large title the page is empty until the title has gone.
                    val start = if (isLarge) largeHeight * 0.5f else 0f
                    val way = if (isLarge) largeHeight * 0.5f else with(density) { EdgeRoom.toPx() }
                    showsEdge.value * (state.scrolled - start) / way
                },
            )
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .height(BarHeight)
                    .padding(horizontal = BarInset),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val buttons = if (isOverArt) BarButtons.Clear else BarButtons.Glass
                if (onBack != null && LocalHasWayBack.current) {
                    CompositionLocalProvider(LocalBarButtons provides buttons) {
                        IconButton(OnvoIcon.ArrowLeft, tr("common.back"), onBack)
                    }
                }
                Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                    when {
                        titleContent != null -> titleContent()
                        isLarge -> Fade(isCovering) { SmallTitle(title, subtitle, Modifier.clearAndSetSemantics {}) }
                        else -> SmallTitle(title, subtitle, Modifier.semantics(mergeDescendants = true) { heading() })
                    }
                }
                CompositionLocalProvider(LocalBarButtons provides buttons) { actions() }
            }
        }
    }
}

@Composable
private fun SmallTitle(
    title: String,
    subtitle: String?,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(title, style = OnvoTheme.type.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Makes an empty box longer without a change for what is around it. */
internal fun Modifier.reachDown(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity).offset(vertical = by.roundToPx()))
    layout(placeable.width, placeable.height - by.roundToPx()) { placeable.place(0, 0) }
}

internal val BarHeight = 56.dp
private val BarInset = 12.dp

/** The soft edge ends below the buttons. */
private val EdgeRoom = 24.dp
