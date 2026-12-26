package me.onvo.shared.tools.code

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.tools.CodeSnippet
import me.onvo.shared.tools.DrawingResult
import me.onvo.shared.tools.codeStyle
import me.onvo.shared.tools.encodePng

/** Makes a picture out of code, which looks the same in every app that shows the post. */
internal class CodePainter(
    private val measurer: TextMeasurer,
    private val code: TextStyle,
    private val label: TextStyle,
) {
    /** Call it on the main thread, it does the slow part somewhere else. */
    suspend fun picture(snippet: CodeSnippet): DrawingResult {
        val text = paintedCode(snippet.code.trimEnd().replace("\t", CodeTyping.INDENT), snippet.language, OnvoColors.Dark)
        val density = Density(1f)
        val room = Constraints(maxWidth = WIDTH - 2 * (MARGIN + INSET))

        fun measure(
            size: Float,
            wraps: Boolean,
        ) = measurer.measure(
            text,
            code.copy(fontSize = size.sp),
            softWrap = wraps,
            constraints = if (wraps) room else Constraints(),
            density = density,
        )
        // As large as the longest line allows. Lines that would be tiny wrap instead.
        val natural = measure(LARGEST, false)
        val letters = (LARGEST * room.maxWidth / natural.size.width.coerceAtLeast(1)).coerceIn(SMALLEST, LARGEST)
        var layout: TextLayoutResult = measure(letters, true)
        val most = MOST_HEIGHT - 2 * (MARGIN + INSET) - HEADER
        if (layout.size.height > most) layout = measure((letters * most / layout.size.height).coerceAtLeast(TINIEST), true)
        val title = measurer.measure(snippet.language.title, label.copy(fontSize = 30.sp), density = density)
        val height = (layout.size.height + 2 * (MARGIN + INSET) + HEADER).coerceIn(LEAST_HEIGHT, MOST_HEIGHT)

        val image = ImageBitmap(WIDTH, height)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(WIDTH.toFloat(), height.toFloat())) {
            drawRect(OnvoColors.Lemon)
            val card = Size(size.width - 2f * MARGIN, size.height - 2f * MARGIN)
            drawRoundRect(OnvoColors.Dark.card, Offset(MARGIN.toFloat(), MARGIN.toFloat()), card, CornerRadius(40f))
            val start = (MARGIN + INSET).toFloat()
            drawText(title, OnvoColors.Dark.textSecondary, Offset(start, start))
            val free = card.height - 2 * INSET - HEADER - layout.size.height
            drawText(layout, OnvoColors.Dark.text, Offset(start, start + HEADER + (free / 2).coerceAtLeast(0f)))
        }
        return withContext(Dispatchers.Default) { DrawingResult(image.encodePng(), WIDTH, height) }
    }

    private companion object {
        const val WIDTH = 1080
        const val MOST_HEIGHT = 1350
        const val LEAST_HEIGHT = 720
        const val MARGIN = 48
        const val INSET = 52
        const val HEADER = 76
        const val LARGEST = 44f
        const val SMALLEST = 25f
        const val TINIEST = 14f
    }
}

@Composable
internal fun rememberCodePainter(): CodePainter {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val code = codeStyle()
    val label = OnvoTheme.type.label
    return remember(measurer, code, label) { CodePainter(measurer, code, label) }
}
