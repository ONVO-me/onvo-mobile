package me.onvo.design.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * Keeps the main action of a page within reach of the thumb. It has no surface of its own: the buttons
 * float, and the content fades behind them. Use the glass button kinds here, and solid kinds in sheets.
 * Give it to `OnvoPage(bottomBar = …)`, which ends the content above it.
 */
@Composable
fun BottomActionBar(
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val canvas = OnvoTheme.colors.canvas
    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = fadeIn(OnvoMotion.fade()) + if (reduceMotion) fadeIn() else slideInVertically(OnvoMotion.layout()) { it },
        exit = fadeOut(OnvoMotion.fade()) + if (reduceMotion) fadeOut() else slideOutVertically(OnvoMotion.layout()) { it },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val scrim =
                        Brush.verticalGradient(
                            0f to canvas.copy(alpha = 0f),
                            0.55f to canvas.copy(alpha = 0.86f),
                            1f to canvas,
                        )
                    onDrawBehind { drawRect(scrim) }
                }.windowInsetsPadding(
                    // Above the keyboard, the system bar or the tab bar, whichever reaches higher.
                    WindowInsets.safeDrawing
                        .union(WindowInsets(bottom = LocalBottomInset.current))
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/** Lets the content fade into the page at its edges, where bars without a surface float over it. */
@Composable
fun Modifier.fadeUnderBars(
    top: Dp = 0.dp,
    bottom: Dp = 96.dp,
    color: Color = OnvoTheme.colors.canvas,
): Modifier = drawWithCache {
    val clear = color.copy(alpha = 0f)
    val topHeight = top.toPx()
    val topBrush = if (topHeight > 0f) Brush.verticalGradient(listOf(color, clear), 0f, topHeight) else null
    val bottomHeight = bottom.toPx()
    val bottomStart = size.height - bottomHeight
    val bottomBrush = if (bottomHeight > 0f) Brush.verticalGradient(listOf(clear, color), bottomStart, size.height) else null
    onDrawWithContent {
        drawContent()
        if (topBrush != null) {
            drawRect(topBrush, size = Size(size.width, topHeight))
        }
        if (bottomBrush != null) {
            drawRect(bottomBrush, Offset(0f, bottomStart), Size(size.width, bottomHeight))
        }
    }
}
