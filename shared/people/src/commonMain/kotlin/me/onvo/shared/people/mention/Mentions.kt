package me.onvo.shared.people.mention

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Finds and writes `@names` in a text. The same rules as the server and the web client. */
object Mentions {
    private val name = Regex("(?<![\\p{L}\\p{N}_@])@([a-z0-9_]{2,30})(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE)
    private val typing = Regex("(?:^|[^\\p{L}\\p{N}_@])@([a-z0-9_]{0,30})$", RegexOption.IGNORE_CASE)
    private val rest = Regex("^[a-z0-9_]*", RegexOption.IGNORE_CASE)

    /** A name in a text. [username] is in lower case, [range] includes the @. */
    @Immutable
    data class Found(
        val range: IntRange,
        val username: String,
    )

    /** Every name that stands alone. Whether it is somebody is for the caller to know. */
    fun find(text: String): List<Found> = if ('@' !in text) {
        emptyList()
    } else {
        name.findAll(text).map { Found(it.range, it.groupValues[1].lowercase()) }.toList()
    }

    /** The part of a name that is being typed in front of [caret], or null. */
    fun query(
        text: String,
        caret: Int = text.length,
    ): String? = typing
        .find(text.substring(0, caret.coerceIn(0, text.length)))
        ?.groupValues
        ?.get(1)
        ?.lowercase()

    /** Puts a chosen name in the place of the letters typed so far, and the caret behind it. */
    fun complete(
        value: TextFieldValue,
        username: String,
    ): TextFieldValue {
        val caret = value.selection.min
        val query = query(value.text, caret) ?: return value
        val start = caret - query.length - 1
        // Letters behind the caret belong to the same name.
        val end =
            value.selection.max +
                rest
                    .find(value.text.substring(value.selection.max))
                    ?.value
                    .orEmpty()
                    .length
        val after = value.text.substring(end)
        val word = "@$username"
        val space = if (after.firstOrNull()?.isWhitespace() == true) "" else " "
        val next = value.text.substring(0, start) + word + space + after
        return TextFieldValue(next, TextRange(start + word.length + 1))
    }

    /** For a field that knows no caret. The name stands at the end of the text. */
    fun complete(
        text: String,
        username: String,
    ): String = complete(TextFieldValue(text, TextRange(text.length)), username).text

    /** The text with an @ at the caret that starts a new name. */
    fun start(value: TextFieldValue): TextFieldValue {
        val from = value.selection.min
        if (value.selection.collapsed && query(value.text, from) == "") return value
        val before = value.text.substring(0, from)
        val sign = if (before.isEmpty() || before.last().isWhitespace()) "@" else " @"
        return TextFieldValue(before + sign + value.text.substring(value.selection.max), TextRange(from + sign.length))
    }
}
