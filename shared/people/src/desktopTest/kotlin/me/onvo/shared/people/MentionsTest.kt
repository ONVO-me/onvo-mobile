package me.onvo.shared.people

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.shared.people.mention.Mentions

class MentionsTest {
    private fun names(text: String) = Mentions.find(text).map { text.substring(it.range) }

    /** `|` is the caret. */
    private fun field(text: String) = TextFieldValue(text.replace("|", ""), TextRange(text.indexOf('|')))

    private fun TextFieldValue.shown() = text.substring(0, selection.start) + "|" + text.substring(selection.start)

    @Test
    fun namesStandAlone() {
        assertEquals(listOf("@maya"), names("hi @maya"))
        assertEquals(listOf("@maya", "@LEO"), names("@maya, @LEO!"))
        assertEquals(listOf("@maya"), names("مرحبا @maya"))
        assertEquals(listOf("@maya_123"), names("@maya_123."))
        for (text in listOf("mail@maya.com", "@@maya", "@a", "مرحبا@maya", "nothing")) assertEquals(emptyList(), names(text), text)
        assertEquals("leo", Mentions.find("@LEO").single().username)
    }

    @Test
    fun theLettersBeforeTheCaretAreSearched() {
        val expected =
            mapOf(
                "@" to "",
                "hi @" to "",
                "hi @ma" to "ma",
                "(@ma" to "ma",
                "😂@Le" to "le",
                "hi@ma" to null,
                "hi @ma " to null,
                "م@ma" to null,
            )
        for ((text, query) in expected) assertEquals(query, Mentions.query(text), text)
        assertEquals("ma", Mentions.query("hi @maya and more", caret = 6))
        assertNull(Mentions.query("hi @maya", caret = 2))
    }

    @Test
    fun aChosenNameReplacesTheWholeWord() {
        assertEquals("hi @maya |", Mentions.complete(field("hi @ma|"), "maya").shown())
        assertEquals("hi @maya |there", Mentions.complete(field("hi @ma|xy there"), "maya").shown(), "one space is enough")
        assertEquals("@maya |مرحبا", Mentions.complete(field("@m| مرحبا"), "maya").shown())
        assertEquals("nothing|", Mentions.complete(field("nothing|"), "maya").shown())
    }

    @Test
    fun aButtonStartsAName() {
        assertEquals("@|", Mentions.start(field("|")).shown())
        assertEquals("hi @|", Mentions.start(field("hi|")).shown())
        assertEquals("hi @|", Mentions.start(field("hi |")).shown())
        assertEquals("hi @|", Mentions.start(field("hi @|")).shown())
    }
}
