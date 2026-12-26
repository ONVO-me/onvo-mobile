package me.onvo.shared.tools.drawing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Everything within reach of the thumb: size, colors, pens. */
@Composable
internal fun BoardDock(
    tools: BoardTools,
    onSettings: () -> Unit,
    onMoreColors: () -> Unit,
    onHaptic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SizeRow(tools, onSettings, Modifier.widthIn(max = OnvoSize.readable))
        ColorRow(tools.color, tools.ownColors, {
            onHaptic()
            tools.choose(it)
        }, onMoreColors)
        Row(
            Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth().padding(horizontal = OnvoSpacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pens(tools, onHaptic)
            Extras(tools, onHaptic)
        }
    }
}

/** The same for a screen that is wider than high, as a column beside the paper. */
@Composable
internal fun BoardSidebar(
    tools: BoardTools,
    onSettings: () -> Unit,
    onMoreColors: () -> Unit,
    onHaptic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        ColorRow(tools.color, tools.ownColors, {
            onHaptic()
            tools.choose(it)
        }, onMoreColors, isVertical = true)
        Column(Modifier.widthIn(max = 220.dp).verticalScroll(rememberScrollState())) {
            SizeRow(tools, onSettings)
            Row { Pens(tools, onHaptic) }
            Row(Modifier.padding(top = OnvoSpacing.sm), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Extras(tools, onHaptic)
            }
        }
    }
}

@Composable
private fun SizeRow(
    tools: BoardTools,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.padding(horizontal = OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
        val isErasing = tools.mode == BoardMode.Ink(InkTool.Eraser)
        val color = if (isErasing) OnvoTheme.colors.textTertiary else tools.color
        val edge = OnvoTheme.colors.hairline
        Canvas(Modifier.size(36.dp)) {
            // The ink is a third of this wide on a common phone. Larger sizes only need to feel larger.
            val radius = (2.dp.toPx() + tools.size * 14.dp.toPx())
            drawCircle(color, radius)
            drawCircle(
                edge,
                radius,
                style =
                    androidx.compose.ui.graphics.drawscope
                        .Stroke(1.dp.toPx()),
            )
        }
        InkSlider({ tools.size }, { tools.size = it }, tr("tools.draw.size"), Modifier.weight(1f))
        IconButton(OnvoIcon.Sliders, tr("tools.draw.settings"), onSettings)
    }
}

@Composable
private fun Pens(
    tools: BoardTools,
    onHaptic: () -> Unit,
) {
    for (tool in InkTool.entries) {
        val mode = BoardMode.Ink(tool)
        PenButton(tool, tools.mode == mode, tools.color, {
            onHaptic()
            tools.choose(mode)
        })
    }
}

@Composable
private fun Extras(
    tools: BoardTools,
    onHaptic: () -> Unit,
) {
    var showsShapes by remember { mutableStateOf(false) }
    val shape = (tools.mode as? BoardMode.Shape)?.kind
    Box {
        GlyphButton(shape?.glyph ?: ToolGlyph.Shapes, tr("tools.draw.shapes"), shape != null) { showsShapes = true }
        OnvoMenu(
            showsShapes,
            { showsShapes = false },
            ShapeKind.entries
                .map { kind ->
                    MenuEntry(tr("tools.draw." + kind.name.lowercase()), isChecked = shape == kind) {
                        onHaptic()
                        tools.choose(BoardMode.Shape(kind))
                    }
                }.toImmutableList(),
        )
    }
    GlyphButton(ToolGlyph.Fill, tr("tools.draw.fill"), tools.mode == BoardMode.Fill) {
        onHaptic()
        tools.choose(BoardMode.Fill)
    }
}

@Composable
internal fun GlyphButton(
    glyph: ToolGlyph,
    label: String,
    isOn: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .size(OnvoSize.touch)
            .selectable(isOn, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (isOn) Box(Modifier.size(44.dp).background(colors.fillPressed, CircleShape).border(2.dp, colors.text, CircleShape))
        ToolGlyphIcon(glyph, tint = colors.text)
    }
}
