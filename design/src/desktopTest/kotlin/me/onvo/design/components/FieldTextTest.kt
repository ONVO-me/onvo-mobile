package me.onvo.design.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FieldTextTest {
    private fun typed(
        text: String,
        cursor: Int = text.length,
    ) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun `late echoes of fast typing change nothing`() {
        val field = FieldText("")
        for (text in listOf("h", "he", "hel", "hell")) assertEquals(text, field.type(typed(text)))
        field.receive("h")
        field.receive("hel")
        assertEquals("hell", field.value.text)
        field.receive("hell")
        assertEquals(TextRange(4), field.value.selection)
    }

    @Test
    fun `the owner clears a sent message`() {
        val field = FieldText("")
        field.type(typed("hi"))
        field.receive("hi")
        field.receive("")
        assertEquals("", field.value.text)
    }

    @Test
    fun `the owner rewrites what was typed and the cursor stays`() {
        val field = FieldText("name")
        field.type(typed("nAame", cursor = 2))
        field.receive("naame")
        assertEquals("naame", field.value.text)
        assertEquals(TextRange(2), field.value.selection)
    }

    @Test
    fun `a completed name puts the cursor behind it`() {
        val field = FieldText("")
        field.type(typed("hi @ma"))
        field.receive("hi @maya ")
        assertEquals(TextRange(9), field.value.selection)
    }

    @Test
    fun `a refused change goes away in the end`() {
        val field = FieldText("12")
        field.type(typed("12x"))
        field.settle("12")
        assertEquals("12", field.value.text)
    }

    @Test
    fun `moving the cursor is not a change`() {
        val field = FieldText("abc")
        assertNull(field.type(typed("abc", cursor = 1)))
        assertEquals(TextRange(1), field.value.selection)
    }

    @Test
    fun `a code keeps only its digits`() {
        assertEquals("123456", codeDigits("Your code: 123 456.", 6))
        assertEquals("123456", codeDigits("١٢٣٤٥٦", 6))
        assertEquals("1234", codeDigits("123456", 4))
    }
}
