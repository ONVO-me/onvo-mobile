package me.onvo.feature.stories.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story

class StoryTextTest {
    @Test
    fun `names and links on lines of their own become buttons`() {
        val found = StoryText.of("Look at this\n@leo @maya\nhttps://www.example.com/a?b=1")
        assertEquals("Look at this", found.text)
        assertEquals(listOf("@leo", "@maya", "https://www.example.com/a?b=1"), found.tags.map { it.raw })
        assertEquals("example.com", (found.tags.last() as StoryTag.Link).host)
    }

    @Test
    fun `a name inside a sentence stays there`() {
        val found = StoryText.of("With @leo at https://example.com/sea.")
        assertEquals("With @leo at https://example.com/sea.", found.text)
        assertTrue(found.tags.isEmpty())
    }

    @Test
    fun `a line with other words is not a row of buttons`() {
        assertEquals("one\nby @leo", StoryText.of("one\nby @leo").text)
        assertEquals("mail a@b.co", StoryText.of("mail a@b.co").text)
        assertEquals(1, StoryText.of("@leo\n\n@Leo").tags.size)
        assertTrue(StoryText.of("").isEmpty)
    }

    @Test
    fun `the address of a story names its author`() {
        assertEquals("https://onvo.me/user7?story=5", Story("5", Author("7", "user7")).address("https://onvo.me/"))
    }
}
