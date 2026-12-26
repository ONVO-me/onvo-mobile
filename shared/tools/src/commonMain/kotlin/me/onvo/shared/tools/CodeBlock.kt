package me.onvo.shared.tools

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.tools.code.paintedCode

/** The letters of all code: one width each, and always from left to right. */
@Composable
internal fun codeStyle(): TextStyle = OnvoTheme.type.meta.copy(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.5f.sp,
    lineHeight = 1.5f.em,
    textDirection = TextDirection.Ltr,
    textAlign = TextAlign.Left,
)

/**
 * Code inside a post, a reply or a message. [CodeText.parts] finds it in the text.
 *
 * @param collapsedLines longer code folds, with a button that shows the rest.
 */
@Suppress("DEPRECATION")
@Composable
fun CodeBlock(
    code: String,
    language: CodeLanguage,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 14,
    showsLineNumbers: Boolean = false,
) {
    val colors = OnvoTheme.colors
    val clipboard = LocalClipboardManager.current
    val toasts = LocalToasts.current
    val copied = tr("tools.code.copied")
    val lines = remember(code) { code.count { it == '\n' } + 1 }
    // Two more lines are not worth a button.
    val folds = lines > collapsedLines + 2
    var isOpen by rememberSaveable(code) { mutableStateOf(false) }
    val painted = remember(code, language, colors) { paintedCode(code, language, colors) }
    val shown =
        remember(painted, isOpen, folds, collapsedLines) {
            if (folds && !isOpen) painted.subSequence(0, code.endOfLine(collapsedLines)) else painted
        }
    val spoken = tr("tools.code.a11y", "language" to language.title)
    Column(
        modifier
            .fillMaxWidth()
            .clip(OnvoShape.lg)
            .background(colors.fill)
            .animateContentSize(OnvoMotion.layout())
            .semantics { contentDescription = spoken },
    ) {
        Row(Modifier.padding(start = OnvoSpacing.md, end = OnvoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(language.title, Modifier.weight(1f), style = OnvoTheme.type.caption, color = colors.textSecondary)
            IconButton(OnvoIcon.Copy, tr("tools.code.copy"), {
                clipboard.setText(AnnotatedString(code))
                toasts.success(copied)
            }, size = 36.dp)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.padding(bottom = OnvoSpacing.md)) {
                if (showsLineNumbers) {
                    LineNumbers(if (folds && !isOpen) collapsedLines else lines, Modifier.padding(start = OnvoSpacing.md))
                }
                Box(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.md)) {
                    SelectionContainer { Text(shown, style = codeStyle(), color = colors.text, softWrap = false) }
                }
            }
        }
        if (folds) {
            val title = if (isOpen) tr("tools.code.less") else trPlural("tools.code.all", lines)
            OnvoButton(title, { isOpen = !isOpen }, kind = ButtonKind.Plain, size = ButtonSize.Small, fullWidth = true)
        }
    }
}

@Composable
internal fun LineNumbers(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val numbers = remember(count) { (1..count).joinToString("\n") }
    DisableSelection {
        Text(
            numbers,
            modifier,
            style = codeStyle().copy(textAlign = TextAlign.Right),
            color = OnvoTheme.colors.textTertiary,
            softWrap = false,
        )
    }
}

private fun String.endOfLine(count: Int): Int {
    var end = -1
    repeat(count) { end = indexOf('\n', end + 1).also { next -> if (next < 0) return length } }
    return end
}
