package me.onvo.design.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import me.onvo.design.text.opticallyCentered
import me.onvo.design.theme.OnvoTheme

/**
 * A text field that grows with its content and then scrolls, for messages and comments. It has no
 * surface of its own: the composer around it brings one, with the padding.
 *
 * With [onSend] the action key of the keyboard sends, and so does Enter on a real keyboard, where
 * Shift and Enter start a new line. Without it both start a new line.
 */
@Composable
fun GrowingTextField(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    maxLines: Int = 6,
    enabled: Boolean = true,
    style: TextStyle = OnvoTheme.type.body,
    focusRequester: FocusRequester? = null,
    onSend: (() -> Unit)? = null,
) {
    val field = rememberFieldText(text)
    val words = style.copy(textDirection = TextDirection.Content)
    val send = { if (field.value.text.isNotBlank()) onSend?.invoke() }
    BareField(
        field = field,
        onTextChange = onTextChange,
        modifier =
            modifier
                .then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
                .semantics { contentDescription = prompt }
                .onPreviewKeyEvent { event ->
                    val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (onSend == null || !isEnter || event.isShiftPressed) return@onPreviewKeyEvent false
                    // Letters that are still being put together belong to the keyboard.
                    if (field.value.composition != null) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) send()
                    true
                },
        enabled = enabled,
        style = words,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = if (onSend == null) ImeAction.Default else ImeAction.Send,
            ),
        keyboardActions = KeyboardActions(onSend = { send() }),
        source = remember { MutableInteractionSource() },
        singleLine = false,
        minLines = minLines,
        maxLines = maxLines,
    ) { inner ->
        Box(Modifier.opticallyCentered(style, field.value.text.ifEmpty { prompt })) {
            if (field.value.text.isEmpty()) Prompt(prompt, words, maxLines = maxOf(1, minLines))
            inner()
        }
    }
}
