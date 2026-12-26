package me.onvo.design.text

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import kotlin.math.roundToInt
import me.onvo.design.theme.OnvoTheme

/**
 * One line of text inside a button, chip, badge or tab. Gellix sits low in its line box, so the
 * text is lifted until it looks centered. Its layout does not change.
 */
@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.label,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier.opticallyCentered(style, text),
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
    )
}

/** The lift of [Label] for texts that are drawn in another way, such as a field or a counter. */
fun Modifier.opticallyCentered(
    style: TextStyle,
    text: String = "",
): Modifier = if (text.hasArabic()) {
    this
} else {
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val lift = (style.fontSize.orBody().toPx() * sink(style.fontWeight)).roundToInt()
        layout(placeable.width, placeable.height) { placeable.place(0, -lift) }
    }
}

/** Digits of equal width, for numbers that change in place: counters, timers, scores. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** How far below the middle of its line box a capital letter of Gellix sits, in em. */
private fun sink(weight: FontWeight?): Float = when (weight?.weight ?: 400) {
    in 0..449 -> 0.066f
    in 450..549 -> 0.072f
    in 550..649 -> 0.078f
    in 650..749 -> 0.087f
    else -> 0.094f
}

private fun TextUnit.orBody() = if (isSp) this else TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)

/** Arabic letters already sit in the middle. */
internal fun String.hasArabic() = any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFEFC' }
