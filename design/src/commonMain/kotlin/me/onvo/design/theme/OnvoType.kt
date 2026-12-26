package me.onvo.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The type scale. Sizes are for the default font size of the system and scale with it. */
@Immutable
data class OnvoType(
    val display: TextStyle,
    val largeTitle: TextStyle,
    val title: TextStyle,
    val title2: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val callout: TextStyle,
    val label: TextStyle,
    val meta: TextStyle,
    val caption: TextStyle,
    val number: TextStyle,
) {
    companion object {
        /** Arabic letters are smaller in their box, so they get one more point and no tracking. */
        fun of(
            family: FontFamily,
            isArabic: Boolean,
        ): OnvoType {
            fun style(
                size: Double,
                weight: FontWeight,
                tracking: Double = 0.0,
                line: Double = 1.24,
            ) = TextStyle(
                fontFamily = family,
                fontWeight = weight,
                fontSize = (if (isArabic) size + 1 else size).sp,
                letterSpacing = (if (isArabic) 0.0 else tracking).sp,
                lineHeight = (if (isArabic) line + 0.14 else line).em,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
            return OnvoType(
                display = style(34.0, FontWeight.SemiBold, -0.8, 1.12),
                largeTitle = style(30.0, FontWeight.SemiBold, -0.6, 1.15),
                title = style(24.0, FontWeight.SemiBold, -0.4, 1.18),
                title2 = style(20.0, FontWeight.SemiBold, -0.2, 1.2),
                headline = style(17.0, FontWeight.SemiBold),
                body = style(17.0, FontWeight.Medium, line = 1.42),
                callout = style(16.0, FontWeight.Medium, line = 1.36),
                label = style(15.0, FontWeight.SemiBold),
                meta = style(14.0, FontWeight.Medium, line = 1.32),
                caption = style(12.5, FontWeight.Medium),
                number = style(44.0, FontWeight.SemiBold, -1.0, 1.05),
            )
        }
    }
}
