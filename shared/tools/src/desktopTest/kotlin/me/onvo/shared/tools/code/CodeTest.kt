package me.onvo.shared.tools.code

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.shared.tools.CodeLanguage
import me.onvo.shared.tools.CodeSnippet
import me.onvo.shared.tools.CodeText

class CodeTest {
    private fun found(
        code: String,
        language: CodeLanguage,
    ) = CodeHighlighter.tokens(code, language).map { it.kind to code.substring(it.start, it.end) }

    @Test
    fun `words texts numbers and comments are told apart`() {
        assertEquals(
            listOf(
                CodeTokenKind.Keyword to "const",
                CodeTokenKind.Name to "max",
                CodeTokenKind.Number to "1.5",
                CodeTokenKind.Text to "\"a // b\"",
                CodeTokenKind.Comment to "// end",
            ),
            found("const x = max(1.5, \"a // b\") // end", CodeLanguage.JavaScript),
        )
    }

    @Test
    fun `half written code is painted up to where it stops`() {
        assertEquals(listOf(CodeTokenKind.Text to "\"open", CodeTokenKind.Keyword to "val"), found("\"open\nval", CodeLanguage.Kotlin))
        assertEquals(listOf(CodeTokenKind.Comment to "/* open\nval"), found("/* open\nval", CodeLanguage.Kotlin))
        assertEquals(listOf(CodeTokenKind.Text to "\"a\\"), found("\"a\\", CodeLanguage.Json))
        assertEquals(listOf(CodeTokenKind.Tag to "<a"), found("<a", CodeLanguage.Html))
    }

    @Test
    fun `every language keeps its tokens inside of the code and in order`() {
        val code = "<p class=\"x\">if (a) { \"b\": 'c' } # d // e -- f /* g */ @h \$i `j` 0x1F</p><!-- k"
        for (language in CodeLanguage.entries) {
            var end = 0
            for (token in CodeHighlighter.tokens(code, language)) {
                assertTrue(token.start >= end && token.end in token.start + 1..code.length, "$language $token")
                end = token.end
            }
        }
    }

    @Test
    fun `tags and attributes of a page`() {
        assertEquals(
            listOf(
                CodeTokenKind.Tag to "<canvas",
                CodeTokenKind.Name to "id",
                CodeTokenKind.Text to "\"game\"",
                CodeTokenKind.Tag to "</canvas",
            ),
            found("<canvas id=\"game\"></canvas>", CodeLanguage.Html),
        )
    }

    @Test
    fun `names of an object differ from its values`() {
        assertEquals(
            listOf(CodeTokenKind.Name to "\"name\"", CodeTokenKind.Text to "\"Onvo\"", CodeTokenKind.Keyword to "true"),
            found("{\"name\": \"Onvo\", true}", CodeLanguage.Json),
        )
    }

    @Test
    fun `a very long tag does not break the reader`() {
        val code = "<svg " + "d=\"M0 0\" ".repeat(20_000)
        assertTrue(CodeHighlighter.tokens(code, CodeLanguage.Html).size > 1_000)
    }

    @Test
    fun `a post is split into words and code`() {
        val snippet = CodeSnippet("a = 1\n\nb = 2\n", CodeLanguage.Python)
        val text = "Look:\n\n${snippet.markdown}\nNice"
        assertTrue(CodeText.hasCode(text))
        assertEquals(
            listOf(
                CodeText.Part.Words("Look:"),
                CodeText.Part.Code(CodeSnippet("a = 1\n\nb = 2", CodeLanguage.Python)),
                CodeText.Part.Words("Nice"),
            ),
            CodeText.parts(text),
        )
    }

    @Test
    fun `text without a finished block stays as it is`() {
        for (text in listOf("```js\nlet a", "Use ``` here", "```\n\n```", "plain")) {
            assertEquals(listOf<CodeText.Part>(CodeText.Part.Words(text)), CodeText.parts(text))
        }
        assertFalse(CodeText.hasCode("Use ``` here"))
        assertEquals(CodeLanguage.Plain, CodeLanguage.of("brainfuck"))
        assertEquals(CodeLanguage.TypeScript, CodeLanguage.of("TSX"))
    }

    private fun afterEnter(
        text: String,
        cursor: Int = text.length,
    ): TextFieldValue {
        val before = TextFieldValue(text, TextRange(cursor))
        return CodeTyping.typed(before, TextFieldValue(text.replaceRange(cursor, cursor, "\n"), TextRange(cursor + 1)))
    }

    @Test
    fun `a new line starts below the last one`() {
        assertEquals("  a\n  ", afterEnter("  a").text)
        assertEquals("  if x:\n    ", afterEnter("  if x:").text)
        val between = afterEnter("f() {}", 5)
        assertEquals("f() {\n  \n}", between.text)
        assertEquals(TextRange(8), between.selection)
    }

    @Test
    fun `pasted and deleted text is not changed`() {
        val before = TextFieldValue("  a", TextRange(3))
        val pasted = TextFieldValue("  ab\nc\n", TextRange(7))
        assertEquals(pasted, CodeTyping.typed(before, pasted))
        val deleted = TextFieldValue("a\n", TextRange(2))
        assertEquals(deleted, CodeTyping.typed(TextFieldValue("a\nb", TextRange(3)), deleted))
    }

    @Test
    fun `a symbol replaces the selection`() {
        val result = CodeTyping.insert(TextFieldValue("abc", TextRange(2, 1)), "{")
        assertEquals("a{c", result.text)
        assertEquals(TextRange(2), result.selection)
    }
}
