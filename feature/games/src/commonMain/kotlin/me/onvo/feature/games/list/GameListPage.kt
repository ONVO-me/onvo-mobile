package me.onvo.feature.games.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import me.onvo.design.theme.OnvoSpacing
import me.onvo.feature.games.state.StoreLayout

/** The grid of a page: margins, the notch, and room for the bars at both ends. */
@Composable
internal fun PageGrid(
    layout: StoreLayout,
    padding: PaddingValues,
    state: LazyGridState,
    modifier: Modifier = Modifier,
    columns: Int = layout.columns,
    top: Dp = padding.calculateTopPadding(),
    spacing: Dp = OnvoSpacing.xl,
    content: LazyGridScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        GridCells.Fixed(columns),
        modifier.fillMaxSize(),
        state,
        PaddingValues(
            start = maxOf(layout.margin, padding.calculateStartPadding(direction)),
            end = maxOf(layout.margin, padding.calculateEndPadding(direction)),
            top = top,
            bottom = padding.calculateBottomPadding() + OnvoSpacing.xl,
        ),
        horizontalArrangement = Arrangement.spacedBy(StoreLayout.Gutter),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}
