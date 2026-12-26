package me.onvo.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/** True at the text sizes where things that usually share a line need a line each. */
@Composable
@ReadOnlyComposable
fun isLargeText(): Boolean = LocalDensity.current.fontScale >= 1.5f

/** A line limit that gives way to large text, where one line holds only a few letters. */
@Composable
@ReadOnlyComposable
fun linesFor(
    usual: Int,
    large: Int,
): Int = if (isLargeText()) large else usual

/** For the few places that cannot grow with the text, such as a control inside a bar. */
@Composable
fun CappedText(
    max: Float = 1.3f,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val capped = remember(density, max) { if (density.fontScale <= max) density else Density(density.density, max) }
    CompositionLocalProvider(LocalDensity provides capped, content = content)
}

/** The size of an icon beside a text. It grows with the letters, up to the point where rows would overflow. */
@Composable
@ReadOnlyComposable
internal fun Dp.besideText(): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

/** The height of one line, to put an icon in the middle of the first line of a longer text. */
@Composable
@ReadOnlyComposable
internal fun TextStyle.firstLine(): Dp =
    with(LocalDensity.current) { if (lineHeight.isEm) fontSize.toDp() * lineHeight.value else lineHeight.toDp() }

/** How far something is faded while it cannot be used. */
internal const val DISABLED_ALPHA = 0.42f
