package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * A solid surface for content that belongs together. Glass is for things that float, and a card
 * never sits inside another card.
 *
 * [isRaised] is for cards on a sheet, which is already lighter than the page.
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    padding: Dp = OnvoSpacing.lg,
    spacing: Dp = OnvoSpacing.md,
    isRaised: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().cardSurface(isRaised = isRaised).padding(padding),
        Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** The background of a card without its padding, for covers and lists that reach the edge. */
@Composable
fun Modifier.cardSurface(
    shape: Shape = OnvoShape.card,
    isRaised: Boolean = false,
): Modifier {
    val colors = OnvoTheme.colors
    // White on white needs an outline. Dark surfaces already differ in tone.
    val outline = if (isRaised) Modifier.border(onePixel(), colors.hairline, shape) else Modifier
    return then(outline).clip(shape).background(if (isRaised) colors.cardRaised else colors.card)
}

/** A line of one physical pixel, at any density. */
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) {
    val size = if (isVertical) Modifier.fillMaxHeight().width(onePixel()) else Modifier.fillMaxWidth().height(onePixel())
    Box(modifier.then(size).background(OnvoTheme.colors.hairline))
}

@Composable
internal fun onePixel(): Dp = with(LocalDensity.current) { 1f.toDp() }
