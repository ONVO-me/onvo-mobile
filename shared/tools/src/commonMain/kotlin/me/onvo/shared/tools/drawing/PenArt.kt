package me.onvo.shared.tools.drawing

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/** One of the four pens, standing in the dock. The chosen one stands higher and wears its color. */
@Composable
internal fun PenButton(
    tool: InkTool,
    isOn: Boolean,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = tr("tools.draw." + tool.name.lowercase())
    val rise by animateDpAsState(if (isOn) 2.dp else 20.dp, OnvoMotion.pop(), label = "pen")
    // The pens are light things on both themes, else black ink would disappear on a black dock.
    val body = if (OnvoTheme.colors.isDark) Color(0xFFE4E8DE) else Color(0xFFFFFFFF)
    val edge = if (OnvoTheme.colors.isDark) Color(0xFF8B9184) else Color(0xFFC4CABB)
    Box(
        modifier
            .size(52.dp, 72.dp)
            .selectable(isOn, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .clipToBounds(),
    ) {
        Canvas(Modifier.fillMaxSize().offset { IntOffset(0, rise.roundToPx()) }) {
            when (tool) {
                InkTool.Pen -> pen(ink, body, edge)
                InkTool.Marker -> marker(ink, body, edge)
                InkTool.Highlighter -> highlighter(ink, body, edge)
                InkTool.Eraser -> eraser(body, edge)
            }
        }
    }
}

private fun DrawScope.outlined(
    path: Path,
    fill: Color,
    edge: Color,
) {
    drawPath(path, fill)
    drawPath(path, edge, style = Stroke(1.dp.toPx()))
}

/** From the shoulders down to the edge of the dock. */
private fun DrawScope.barrel(
    halfWidth: Float,
    top: Float,
    body: Color,
    edge: Color,
    band: Color,
) {
    val x = center.x
    val rest =
        Path().apply {
            moveTo(x - halfWidth, size.height + 40f)
            lineTo(x - halfWidth, top)
            lineTo(x + halfWidth, top)
            lineTo(x + halfWidth, size.height + 40f)
            close()
        }
    outlined(rest, body, edge)
    drawRect(band, Offset(x - halfWidth, top + 10.dp.toPx()), Size(halfWidth * 2, 5.dp.toPx()))
}

private fun DrawScope.pen(
    ink: Color,
    body: Color,
    edge: Color,
) {
    val x = center.x
    val half = 9.dp.toPx()
    val top = 4.dp.toPx()
    val shoulders = 26.dp.toPx()
    val cone =
        Path().apply {
            moveTo(x, top)
            lineTo(x + half, shoulders)
            lineTo(x - half, shoulders)
            close()
        }
    barrel(half, shoulders, body, edge, ink)
    outlined(cone, body, edge)
    val part = 0.38f
    outlined(
        Path().apply {
            moveTo(x, top)
            lineTo(x + half * part, top + (shoulders - top) * part)
            lineTo(x - half * part, top + (shoulders - top) * part)
            close()
        },
        ink,
        edge,
    )
}

private fun DrawScope.marker(
    ink: Color,
    body: Color,
    edge: Color,
) {
    val x = center.x
    val half = 12.dp.toPx()
    val tip = 4.5f.dp.toPx()
    val top = 5.dp.toPx()
    val neck = 14.dp.toPx()
    val shoulders = 24.dp.toPx()
    drawRoundRect(ink, Offset(x - tip, top), Size(tip * 2, neck), CornerRadius(tip))
    drawRoundRect(edge, Offset(x - tip, top), Size(tip * 2, neck), CornerRadius(tip), Stroke(1.dp.toPx()))
    barrel(half, shoulders, body, edge, ink)
    outlined(
        Path().apply {
            moveTo(x - tip * 1.5f, neck)
            lineTo(x + tip * 1.5f, neck)
            lineTo(x + half, shoulders)
            lineTo(x - half, shoulders)
            close()
        },
        body,
        edge,
    )
}

private fun DrawScope.highlighter(
    ink: Color,
    body: Color,
    edge: Color,
) {
    val x = center.x
    val half = 14.dp.toPx()
    val tip = 8.dp.toPx()
    val top = 5.dp.toPx()
    val neck = 17.dp.toPx()
    val shoulders = 26.dp.toPx()
    outlined(
        Path().apply {
            moveTo(x - tip, top + 6.dp.toPx())
            lineTo(x + tip, top)
            lineTo(x + tip, neck)
            lineTo(x - tip, neck)
            close()
        },
        ink.copy(alpha = 0.75f),
        edge,
    )
    barrel(half, shoulders, body, edge, ink.copy(alpha = 0.75f))
    outlined(
        Path().apply {
            moveTo(x - tip * 1.2f, neck)
            lineTo(x + tip * 1.2f, neck)
            lineTo(x + half, shoulders)
            lineTo(x - half, shoulders)
            close()
        },
        body,
        edge,
    )
}

private fun DrawScope.eraser(
    body: Color,
    edge: Color,
) {
    val x = center.x
    val half = 13.dp.toPx()
    val top = 8.dp.toPx()
    val corner = CornerRadius(7.dp.toPx())
    drawRoundRect(Color(0xFFF2A3B3), Offset(x - half, top), Size(half * 2, 40.dp.toPx()), corner)
    barrel(half, 27.dp.toPx(), body, edge, edge)
}
