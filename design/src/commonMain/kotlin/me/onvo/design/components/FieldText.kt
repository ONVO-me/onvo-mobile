package me.onvo.design.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.delay
import me.onvo.design.theme.OnvoTheme

/**
 * The text of a field, between the keyboard and the owner of the text.
 *
 * View models answer a key press a moment later, through a flow. A field that waits for that
 * answer loses letters and moves the cursor when somebody types fast. So the field shows what
 * was typed at once, ignores the echo of its own words and takes over every other change.
 */
@Stable
internal class FieldText(
    text: String,
) {
    var value by mutableStateOf(TextFieldValue(text, TextRange(text.length)))
        private set

    /** What the owner was told and has not answered yet, oldest first. */
    private val sent = ArrayDeque<String>()

    /** Returns the new text when it differs, null when only the cursor moved. */
    fun type(next: TextFieldValue): String? {
        val isNew = next.text != value.text
        value = next
        if (!isNew) return null
        sent.addLast(next.text)
        if (sent.size > MOST_ECHOES) sent.removeFirst()
        return next.text
    }

    /** Empties the field at once. Returns the new text, or null when it was empty. */
    fun clear(): String? = type(TextFieldValue())

    fun receive(text: String) {
        if (text == value.text) {
            sent.clear()
            return
        }
        val echo = sent.indexOf(text)
        if (echo >= 0) repeat(echo + 1) { sent.removeFirst() } else replace(text)
    }

    /** The owner had time to answer. What it says now counts, even when it refused the change. */
    fun settle(text: String) {
        if (text != value.text) replace(text)
    }

    private fun replace(text: String) {
        val wasAtEnd = value.selection.end >= value.text.length
        val cursor = if (wasAtEnd) text.length else value.selection.end.coerceAtMost(text.length)
        value = TextFieldValue(text, TextRange(cursor))
        sent.clear()
    }

    private companion object {
        const val MOST_ECHOES = 64
    }
}

@Composable
internal fun rememberFieldText(text: String): FieldText {
    val field = remember { FieldText(text) }
    // Before the field is drawn, so that a cleared message never flashes up once more.
    remember(text) { field.receive(text) }
    LaunchedEffect(text, field.value.text) {
        delay(600)
        field.settle(text)
    }
    return field
}

/** The plain field all others are made of: ONVO type and colors, and a direction that follows the words. */
@Composable
internal fun BareField(
    field: FieldText,
    onTextChange: (String) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    style: TextStyle,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    source: MutableInteractionSource,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    decoration: @Composable (@Composable () -> Unit) -> Unit,
) {
    val colors = OnvoTheme.colors
    BasicTextField(
        value = field.value,
        onValueChange = { next -> field.type(next)?.let(onTextChange) },
        modifier = modifier,
        enabled = enabled,
        textStyle = style.copy(color = colors.text),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        visualTransformation = visualTransformation,
        interactionSource = source,
        cursorBrush = remember(colors) { SolidColor(colors.accent) },
        decorationBox = decoration,
    )
}
