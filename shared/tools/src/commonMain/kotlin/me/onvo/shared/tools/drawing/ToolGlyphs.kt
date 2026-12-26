package me.onvo.shared.tools.drawing

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Marks that only the drawing board needs, with the line of the icon set. */
internal enum class ToolGlyph(
    val lines: String,
) {
    Shapes(
        "M13.8 6.4a5.2 5.2 0 1 0-7.4 7.4" +
            "M12.2 9.8h6.1a2.2 2.2 0 0 1 2.2 2.2v6.3a2.2 2.2 0 0 1-2.2 2.2h-6.3a2.2 2.2 0 0 1-2.2-2.2v-6.1a2.4 2.4 0 0 1 2.4-2.4z",
    ),
    Line("M5 19L19 5"),
    Arrow("M5 19L18.6 5.4M9.8 5h9.2v9.2"),
    Rectangle("M6.2 5.5h11.6a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-11.6a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"),
    Ellipse("M3.8 12a8.2 6.6 0 1 0 16.4 0a8.2 6.6 0 1 0-16.4 0z"),
    Fill(
        "M9.2 3.6l9 9a1.8 1.8 0 0 1 0 2.5l-4.6 4.6a2.4 2.4 0 0 1-3.4 0l-5.4-5.4a2.4 2.4 0 0 1 0-3.4l6.1-6.1" +
            "M4.3 12.9h14.3M21 17.4c.8 1 1.2 1.7 1.2 2.3a1.2 1.2 0 0 1-2.4 0c0-.6.4-1.3 1.2-2.3z",
    ),
    Pick(
        "M12.6 8l-8 8a2 2 0 0 0-.6 1.4v2.6h2.6a2 2 0 0 0 1.4-.6l8-8" +
            "M11 6.4l6.6 6.6M13.4 8.8l3.3-3.4a2.3 2.3 0 0 1 3.3 3.3l-3.4 3.3",
    ),
    ;

    val vector: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = PathParser().parsePathString(lines).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
    }
}

@Composable
internal fun ToolGlyphIcon(
    glyph: ToolGlyph,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    val vector = remember(glyph) { glyph.vector }
    Image(rememberVectorPainter(vector), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

internal val ShapeKind.glyph: ToolGlyph
    get() =
        when (this) {
            ShapeKind.Line -> ToolGlyph.Line
            ShapeKind.Arrow -> ToolGlyph.Arrow
            ShapeKind.Rectangle -> ToolGlyph.Rectangle
            ShapeKind.Ellipse -> ToolGlyph.Ellipse
        }
