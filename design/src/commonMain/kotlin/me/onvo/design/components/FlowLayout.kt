package me.onvo.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import me.onvo.design.theme.OnvoSpacing

/** Puts things next to each other and starts a new line when the width runs out. [alignment] places shorter lines. */
@Composable
fun FlowLayout(
    modifier: Modifier = Modifier,
    spacing: Dp = OnvoSpacing.sm,
    lineSpacing: Dp = OnvoSpacing.sm,
    alignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable FlowRowScope.() -> Unit,
) = FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(spacing, alignment),
    verticalArrangement = Arrangement.spacedBy(lineSpacing),
    itemVerticalAlignment = Alignment.CenterVertically,
    content = content,
)
