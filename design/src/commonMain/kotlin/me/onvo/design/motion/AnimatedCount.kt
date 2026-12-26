package me.onvo.design.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import me.onvo.design.text.hasArabic
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoTheme

/**
 * A number that rolls to its next value: up when it grows, down when it shrinks. Only the digits
 * that change move. [text] writes the number, for example "1.2K"; TalkBack reads it as one word.
 * Without [isTabular] the digits stand as close as in the text around them.
 */
@Composable
fun AnimatedCount(
    count: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.label,
    color: Color = Color.Unspecified,
    isTabular: Boolean = true,
    text: (Long) -> String = { it.toString() },
) {
    val shown = text(count)
    val digits = if (isTabular) style.tabular() else style
    val semantics = modifier.clearAndSetSemantics { this.text = AnnotatedString(shown) }
    val past = remember { Past(count, shown) }
    if (count != past.count) past.hasChanged = true
    if (!past.hasChanged) {
        // Most counts in a list never change, so they stay one cheap text.
        Text(shown, semantics, style = digits, color = color, maxLines = 1, softWrap = false)
    } else if (shown.hasArabicLetters() || past.text.hasArabicLetters()) {
        // Letters of a word must stay together, or Arabic would lose its joins.
        Rolling(Part(past.count, past.text), Part(count, shown), digits, color, semantics)
    } else {
        // Digits read from left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(semantics) {
                shown.forEachIndexed { index, letter ->
                    // Counted from the end, so that the ones stay the ones when a digit is added.
                    val place = shown.length - index
                    key(place) {
                        val before =
                            past.text
                                .getOrNull(past.text.length - place)
                                ?.toString()
                                .orEmpty()
                        Rolling(Part(past.count, before), Part(count, letter.toString()), digits, color)
                    }
                }
            }
        }
    }
}

/** An `Int` version of the same. */
@Composable
fun AnimatedCount(
    count: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.label,
    color: Color = Color.Unspecified,
    isTabular: Boolean = true,
    text: (Int) -> String = { it.toString() },
) = AnimatedCount(count.toLong(), modifier, style, color, isTabular) { text(it.toInt()) }

/** The number as it first appeared. */
private class Past(
    val count: Long,
    val text: String,
) {
    var hasChanged = false
}

private data class Part(
    val count: Long,
    val text: String,
)

@Composable
private fun Rolling(
    first: Part,
    now: Part,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val motion = OnvoTheme.motion
    val state = remember { MutableTransitionState(first) }
    state.targetState = now
    rememberTransition(state, label = "count").AnimatedContent(
        modifier = modifier,
        contentKey = { it.text },
        transitionSpec = {
            if (motion.isReduced) {
                motion.swap()
            } else {
                val way = if (targetState.count >= initialState.count) 1 else -1
                (slideInVertically(motion.control()) { it * way } + fadeIn(motion.control()))
                    .togetherWith(slideOutVertically(motion.control()) { -it * way } + fadeOut(motion.control()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.control() })
            }
        },
    ) { Text(it.text, style = style, color = color, maxLines = 1, softWrap = false) }
}

private fun String.hasArabicLetters() = hasArabic() && any { it.isLetter() }
