package me.onvo.shared.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.tools.code.CodeTyping
import me.onvo.shared.tools.code.paintedCode
import me.onvo.shared.tools.code.rememberCodePainter

/**
 * The whole screen for a piece of code. It keeps clear of the system bars and the keyboard.
 *
 * @param maxLength room that is left in the post, for `CodeSnippet.markdown`.
 * @param onPicture offers the code as a picture too. That is the way for a post with long code, and
 * other apps show it the same way. Null hides the button.
 */
@Composable
fun CodeEditor(
    onDone: (CodeSnippet) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initial: CodeSnippet = CodeSnippet(""),
    maxLength: Int = Int.MAX_VALUE,
    onPicture: ((CodeSnippet, DrawingResult) -> Unit)? = null,
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial.code, TextRange(initial.code.length)))
    }
    var language by rememberSaveable { mutableStateOf(initial.language) }
    var isPainting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val painter = rememberCodePainter()
    val focus = remember { FocusRequester() }
    val snippet = CodeSnippet(value.text, language)
    val missing = snippet.markdown.length - maxLength
    LaunchedEffect(focus) { focus.requestFocus() }

    Column(
        modifier
            .fillMaxSize()
            .background(OnvoTheme.colors.canvas)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(OnvoIcon.Close, tr("common.close"), onClose)
            Box(Modifier.weight(1f)) { LanguageButton(language, { language = it }) }
            val canUse = value.text.isNotBlank() && missing <= 0
            if (LocalDensity.current.fontScale > 1.3f) {
                IconButton(OnvoIcon.Check, tr("tools.code.use"), { onDone(snippet) }, surface = IconButtonSurface.Action, enabled = canUse)
            } else {
                OnvoButton(tr("tools.code.use"), { onDone(snippet) }, enabled = canUse)
            }
        }
        CodeField(value, { value = CodeTyping.typed(value, it) }, language, focus, Modifier.weight(1f))
        if (missing > 0) {
            Text(
                tr("tools.code.tooLong", "count" to missing),
                Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.danger,
            )
        }
        if (onPicture != null && value.text.isNotBlank()) {
            OnvoButton(
                tr("tools.code.picture"),
                {
                    isPainting = true
                    scope.launch {
                        try {
                            onPicture(snippet, painter.picture(snippet))
                        } finally {
                            isPainting = false
                        }
                    }
                },
                Modifier.padding(horizontal = OnvoSpacing.page),
                icon = OnvoIcon.Image,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
                isLoading = isPainting,
            )
        }
        SymbolBar { value = CodeTyping.insert(value, it) }
    }
}

@Composable
private fun LanguageButton(
    language: CodeLanguage,
    onChange: (CodeLanguage) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val label = tr("tools.code.language")
    Box {
        Row(
            Modifier.pressable({ isOpen = true }, label = label).heightIn(min = OnvoSize.touch).padding(horizontal = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                language.title,
                Modifier.weight(1f, fill = false),
                style = OnvoTheme.type.headline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            me.onvo.design.icons
                .Icon(OnvoIcon.ChevronDown, null, size = 18.dp, tint = OnvoTheme.colors.textSecondary)
        }
        OnvoMenu(
            isOpen,
            { isOpen = false },
            CodeLanguage.entries.map { MenuEntry(it.title, isChecked = it == language) { onChange(it) } }.toImmutableList(),
        )
    }
}

@Composable
private fun CodeField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    language: CodeLanguage,
    focus: FocusRequester,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val label = tr("tools.code.field")
    val style = codeStyle()
    val painting =
        remember(language, colors) {
            VisualTransformation { TransformedText(paintedCode(it.text, language, colors), OffsetMapping.Identity) }
        }
    val lines = remember(value.text) { value.text.count { it == '\n' } + 1 }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val room = maxHeight
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = room)) {
                LineNumbers(lines, Modifier.widthIn(min = 40.dp).padding(start = OnvoSpacing.sm, top = OnvoSpacing.md))
                Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    BasicTextField(
                        value,
                        onChange,
                        Modifier
                            // The empty space beside and below the code belongs to the field too.
                            .heightIn(min = room)
                            .widthIn(min = this@BoxWithConstraints.maxWidth - 48.dp)
                            .padding(OnvoSpacing.md)
                            .focusRequester(focus)
                            .semantics { contentDescription = label }
                            .onPreviewKeyEvent {
                                val isTab = it.key == Key.Tab
                                if (isTab && it.type == KeyEventType.KeyDown) onChange(CodeTyping.insert(value, CodeTyping.INDENT))
                                isTab
                            },
                        textStyle = style.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = painting,
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Ascii,
                            ),
                        decorationBox = { field ->
                            if (value.text.isEmpty()) Text(tr("tools.code.prompt"), style = style, color = colors.textTertiary)
                            field()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SymbolBar(onSymbol: (String) -> Unit) {
    val indent = tr("tools.code.indent")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        ) {
            item("indent") { SymbolKey("⇥", indent) { onSymbol(CodeTyping.INDENT) } }
            items(CodeTyping.symbols, key = { it }) { symbol -> SymbolKey(symbol, symbol) { onSymbol(symbol) } }
        }
    }
}

@Composable
private fun SymbolKey(
    symbol: String,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .pressable(onClick)
            .size(44.dp, OnvoSize.touch)
            .padding(vertical = 2.dp)
            .background(OnvoTheme.colors.fill, OnvoShape.md)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = codeStyle().copy(fontSize = OnvoTheme.type.headline.fontSize), color = OnvoTheme.colors.text)
    }
}
