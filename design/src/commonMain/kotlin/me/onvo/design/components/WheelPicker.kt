package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/**
 * A short list that turns like a wheel, for a handful of values that have an order: hours, minutes,
 * lengths. Every value that passes the middle can be felt, and [onChange] gets the one it stops at.
 * For names use [ListPicker].
 */
@Composable
fun WheelPicker(
    items: ImmutableList<String>,
    index: Int,
    onChange: (Int) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    rows: Int = 5,
    style: TextStyle = OnvoTheme.type.title2.tabular(),
    showsBand: Boolean = true,
    rowHeight: Dp = wheelRow(style),
) {
    val colors = OnvoTheme.colors
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState(index)
    val change by rememberUpdatedState(onChange)
    val chosen by rememberUpdatedState(index)
    val rowPixels = with(LocalDensity.current) { rowHeight.toPx() }
    val middle by remember(rowPixels, items.size) {
        derivedStateOf {
            (list.firstVisibleItemIndex + (list.firstVisibleItemScrollOffset / rowPixels).roundToInt()).coerceIn(
                0,
                items.lastIndex.coerceAtLeast(0),
            )
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { middle }.distinctUntilChanged().drop(1).collect { if (list.isScrollInProgress) haptics.select() }
    }
    LaunchedEffect(list, items.size) {
        snapshotFlow { list.isScrollInProgress }.distinctUntilChanged().drop(1).collect { isMoving ->
            if (!isMoving && middle != chosen) change(middle)
        }
    }
    // The items can change under the same index, and then the wheel stands on the wrong one.
    LaunchedEffect(index, items) { if (index != middle && !list.isScrollInProgress) list.requestScrollToItem(index) }
    Box(
        modifier.height(rowHeight * rows).clearAndSetSemantics {
            contentDescription = label
            stateDescription = items.getOrNull(index).orEmpty()
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..items.lastIndex.toFloat(), (items.size - 2).coerceAtLeast(0))
            setProgress { wanted ->
                val next = wanted.roundToInt().coerceIn(0, items.lastIndex)
                if (next != index) onChange(next)
                next != index
            }
        },
        Alignment.Center,
    ) {
        if (showsBand) WheelBand(rowHeight)
        LazyColumn(
            state = list,
            flingBehavior = rememberSnapFlingBehavior(list),
            contentPadding = PaddingValues(vertical = rowHeight * ((rows - 1) / 2f)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(items.size) { row ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .graphicsLayer {
                            // Rows get smaller and quieter with their distance from the middle.
                            val place = list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / rowPixels
                            val distance = (abs(row - place) / (rows / 2f)).coerceIn(0f, 1f)
                            alpha = 1f - 0.82f * distance
                            val scale = 1f - 0.18f * distance
                            scaleX = scale
                            scaleY = scale
                        }.pressable(onClick = { scope.launch { list.animateScrollToItem(row) } }),
                    Alignment.Center,
                ) { Label(items[row], style = style, color = colors.text) }
            }
        }
    }
}

/** Wheels that belong together need rows of the same height, whatever the size of their letters. */
@Composable
@ReadOnlyComposable
internal fun wheelRow(style: TextStyle): Dp = with(LocalDensity.current) { (style.fontSize.toDp() * 2f).coerceAtLeast(40.dp) }

/** The quiet bar behind the chosen row. Wheels that belong together share one. */
@Composable
internal fun WheelBand(
    height: Dp,
    modifier: Modifier = Modifier,
) = Box(
    modifier
        .fillMaxWidth()
        .height(height)
        .clip(OnvoShape.md)
        .background(OnvoTheme.colors.fill),
)
