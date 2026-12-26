package me.onvo.shared.posts.text

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.posts.desk.LocalPostCommands

/** A piece of code in its colors. Long lines scroll sideways, because a broken line reads wrong. */
@Composable
fun CodeBlock(
    code: String,
    language: String?,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val colors = OnvoTheme.colors
    val commands = LocalPostCommands.current
    val text = remember(code, language, colors) { colored(code, language, colors) }
    // Code is written from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.fillMaxWidth().clip(OnvoShape.xl).background(colors.fill)) {
            Row(
                Modifier.fillMaxWidth().padding(start = OnvoSpacing.lg, end = OnvoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.orEmpty(),
                    Modifier.weight(1f),
                    style = OnvoTheme.type.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(OnvoIcon.Copy, tr("posts.code.copy"), onClick = { commands.copyCode(code) }, size = 40.dp)
            }
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Text(
                    text,
                    Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = OnvoSpacing.lg),
                    style =
                        OnvoTheme.type.meta.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 1.5.em,
                            letterSpacing = 0.sp,
                            textDirection = TextDirection.Ltr,
                        ),
                    color = colors.text,
                    maxLines = maxLines,
                    // An ellipsis without line breaks would leave only the first line.
                    overflow = TextOverflow.Clip,
                    softWrap = false,
                )
            }
        }
    }
}

private fun colored(
    code: String,
    language: String?,
    colors: OnvoColors,
): AnnotatedString = buildAnnotatedString {
    append(code)
    for (span in highlightCode(code, language)) addStyle(SpanStyle(color = colors.of(span.tone)), span.start, span.end)
}

private fun OnvoColors.of(tone: CodeTone): Color = when (tone) {
    CodeTone.Comment -> textSecondary
    CodeTone.Text -> repost
    CodeTone.Number -> star
    CodeTone.Keyword -> heart
    CodeTone.Name -> verified
    CodeTone.Tag -> verified
}
