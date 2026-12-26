package me.onvo.shared.tools.code

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import me.onvo.design.theme.OnvoColors
import me.onvo.shared.tools.CodeLanguage

/** Very long code stays in one color. Nobody reads it in a post, and painting it would take too long. */
private const val MOST_PAINTED = 20_000

internal fun OnvoColors.of(kind: CodeTokenKind): Color = when (kind) {
    CodeTokenKind.Keyword, CodeTokenKind.Tag -> repost
    CodeTokenKind.Text -> star
    CodeTokenKind.Number -> heart
    CodeTokenKind.Name -> verified
    CodeTokenKind.Type -> warning
    CodeTokenKind.Comment -> textTertiary
}

internal fun paintedCode(
    code: String,
    language: CodeLanguage,
    colors: OnvoColors,
): AnnotatedString {
    if (code.length > MOST_PAINTED) return AnnotatedString(code)
    val spans =
        CodeHighlighter.tokens(code, language).map {
            AnnotatedString.Range(SpanStyle(colors.of(it.kind)), it.start, it.end)
        }
    return AnnotatedString(code, spans)
}
