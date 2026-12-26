package me.onvo.shared.tools.drawing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The colors to choose from, first the way to any other color, then the own ones. */
@Composable
internal fun ColorRow(
    chosen: Color,
    own: List<Color>,
    onChoose: (Color) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) {
    val dots: LazyListScope.() -> Unit = {
        item("more") { MoreColors(onMore) }
        items(own, key = { "own" + it.toArgb() }) { ColorDot(it, it == chosen, { onChoose(it) }) }
        items(DrawingColors, key = { it.toArgb() }) { ColorDot(it, it == chosen, { onChoose(it) }) }
    }
    if (isVertical) {
        LazyColumn(modifier, contentPadding = PaddingValues(vertical = OnvoSpacing.sm), content = dots)
    } else {
        LazyRow(
            modifier,
            contentPadding = PaddingValues(horizontal = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.Start,
            content = dots,
        )
    }
}

@Composable
internal fun ColorDot(
    color: Color,
    isOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = tr("tools.draw.colorCode", "code" to color.hex)
    Box(
        modifier
            .size(48.dp)
            .selectable(isOn, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (isOn) Box(Modifier.size(42.dp).border(2.dp, OnvoTheme.colors.text, CircleShape))
        Box(Modifier.size(32.dp).background(color, CircleShape).border(1.dp, OnvoTheme.colors.hairline, CircleShape))
    }
}

@Composable
private fun MoreColors(onClick: () -> Unit) {
    val label = tr("tools.draw.moreColors")
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(false, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(Brush.sweepGradient(Rainbow), CircleShape))
        Box(Modifier.padding(OnvoSpacing.xs).size(16.dp).background(OnvoTheme.colors.card, CircleShape))
    }
}

internal val Rainbow = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color.hsv(it % 360f, 0.85f, 1f) }
