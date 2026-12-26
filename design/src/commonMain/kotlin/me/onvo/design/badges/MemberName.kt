package me.onvo.design.badges

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import me.onvo.design.theme.OnvoTheme

/**
 * A name with its seals. A long name ends in "…", with very large text after two lines; the seals always
 * stay whole, next to the last word.
 *
 * The arguments are the fields of a person as the server sends them.
 */
@Composable
fun MemberName(
    name: String,
    modifier: Modifier = Modifier,
    isVerified: Boolean = false,
    membershipBadge: String? = null,
    creatorBadge: String? = null,
    badges: List<String> = emptyList(),
    style: TextStyle = OnvoTheme.type.headline,
    color: Color = OnvoTheme.colors.text,
    wraps: Boolean = false,
) {
    val marks =
        remember(isVerified, membershipBadge, creatorBadge, badges) {
            BadgeMark.marks(membershipBadge, creatorBadge, badges, isVerified = isVerified)
        }
    MemberName(name, marks, modifier, style, color, wraps)
}

/** @param wraps lets a long name take several lines, for headings. */
@Composable
fun MemberName(
    name: String,
    marks: List<BadgeMark>,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.headline,
    color: Color = OnvoTheme.colors.text,
    wraps: Boolean = false,
) {
    val spoken =
        buildList {
            add(name)
            for (mark in marks) add(mark.title)
        }.joinToString(", ")
    val sealSize = sealSize(style.fontSize)
    val silent = modifier.clearAndSetSemantics { text = AnnotatedString(spoken) }
    if (wraps && marks.isNotEmpty()) {
        WrappingName(name, marks, silent, style, color, sealSize)
        return
    }
    val density = LocalDensity.current
    val side = with(density) { sealSize.toDp() }
    val lines = if (density.fontScale >= LARGE_TEXT) 2 else 1
    Row(silent, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(side * 0.22f)) {
        Text(
            name,
            modifier = Modifier.weight(1f, fill = false),
            // An English name in the Arabic app is cut off at its own end.
            style = style.copy(textDirection = TextDirection.Content),
            color = color,
            maxLines = if (wraps) Int.MAX_VALUE else lines,
            overflow = TextOverflow.Ellipsis,
        )
        BadgeRow(marks, size = side)
    }
}

/** The seals are part of the text here, so they wrap together with the last word. */
@Composable
private fun WrappingName(
    name: String,
    marks: List<BadgeMark>,
    modifier: Modifier,
    style: TextStyle,
    color: Color,
    sealSize: TextUnit,
) {
    val line =
        remember(name, marks) {
            buildAnnotatedString {
                // The marks around the name keep its own direction; the space does not break.
                append("\u2068$name\u2069\u00A0")
                marks.forEachIndexed { index, mark ->
                    // A word joiner and a narrow space keep several seals apart, and on one line.
                    if (index > 0) append("\u2060\u202F")
                    appendInlineContent(mark.artwork.wireName, "\u2060")
                }
            }
        }
    val seals =
        marks.associate { mark ->
            mark.artwork.wireName to
                InlineTextContent(Placeholder(sealSize, sealSize, PlaceholderVerticalAlign.TextCenter)) {
                    BadgeSeal(mark, size = with(LocalDensity.current) { sealSize.toDp() })
                }
        }
    Text(line, modifier, style = style, color = color, inlineContent = seals)
}

private const val LARGE_TEXT = 1.5f

/** A little over the text in rows, a little under it in headings. */
private fun sealSize(font: TextUnit): TextUnit {
    val size = if (font.isSp) font.value else 17f
    return (if (size < 20) (size * 1.06f).roundToInt() else (size * 0.84f).coerceIn(20f, 30f).roundToInt()).sp
}
