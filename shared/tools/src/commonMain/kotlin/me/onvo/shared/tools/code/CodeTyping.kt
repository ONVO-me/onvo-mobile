package me.onvo.shared.tools.code

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** The small helps of an editor: a new line starts where the last one did. */
internal object CodeTyping {
    const val INDENT = "  "

    /** Characters that phones hide two keyboards deep, most used first. */
    val symbols =
        listOf(
            "{",
            "}",
            "(",
            ")",
            "[",
            "]",
            "<",
            ">",
            "=",
            ";",
            ":",
            "\"",
            "'",
            ".",
            ",",
            "/",
            "\\",
            "|",
            "+",
            "-",
            "*",
            "%",
            "!",
            "&",
            "_",
            "$",
            "#",
            "`",
        )

    /** What the field shows after somebody typed. Adds the indent when the change was one new line. */
    fun typed(
        before: TextFieldValue,
        after: TextFieldValue,
    ): TextFieldValue {
        val cursor = after.selection.start
        val isNewLine =
            after.selection.collapsed &&
                cursor > 0 &&
                after.text[cursor - 1] == '\n' &&
                after.text.length == before.text.length - before.selection.length + 1 &&
                cursor == before.selection.min + 1
        if (!isNewLine) return after
        val line = after.text.substring(0, cursor - 1).substringAfterLast('\n')
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val opens = line.trimEnd().lastOrNull()?.let { it in "{([:" } == true
        val added = indent + if (opens) INDENT else ""
        // Between two brackets the closing one gets a line of its own.
        val closes = opens && after.text.getOrNull(cursor)?.let { it in "})]" } == true
        return after.copy(
            text = after.text.replaceRange(cursor, cursor, if (closes) "$added\n$indent" else added),
            selection = TextRange(cursor + added.length),
            composition = null,
        )
    }

    fun insert(
        value: TextFieldValue,
        text: String,
    ): TextFieldValue = value.copy(
        text = value.text.replaceRange(value.selection.min, value.selection.max, text),
        selection = TextRange(value.selection.min + text.length),
        composition = null,
    )
}
