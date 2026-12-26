package me.onvo.shared.posts.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PostTextTest {
    @Test
    fun `a tag is not a link because it leads nowhere`() {
        val text = "hi @maya, see https://onvo.me/games #sea"
        assertEquals(listOf("@maya", "https://onvo.me/games"), postLinks(text).map { text.substring(it.start, it.end) })
    }

    @Test
    fun `code between fences is cut out of the words`() {
        val passages = postPassages("Try this\n```Kotlin\nval a = 1\n\nprintln(a)\n```\nNice")
        assertEquals(
            listOf(
                PostPassage.Words("Try this"),
                PostPassage.Code("val a = 1\n\nprintln(a)", "kotlin"),
                PostPassage.Words("Nice"),
            ),
            passages,
        )
    }

    @Test
    fun `an open fence stays text and nothing is lost`() {
        val body = "Use ``` for code\n```\nnever closed"
        assertEquals(listOf(PostPassage.Words(body)), postPassages(body))
        assertEquals(listOf(PostPassage.Words("```\n```")), postPassages("```\n```"))
        assertEquals(listOf(PostPassage.Words("a\n\nb")), postPassages("a\n\nb"))
    }

    @Test
    fun `code is colored by what it is`() {
        val code = "fun go() { // run\n  val url = \"https://a.b\" + 42\n}"
        val tones = highlightCode(code, "kotlin").map { code.substring(it.start, it.end) to it.tone }
        assertEquals(
            listOf(
                "fun" to CodeTone.Keyword,
                "go" to CodeTone.Name,
                "// run" to CodeTone.Comment,
                "val" to CodeTone.Keyword,
                "\"https://a.b\"" to CodeTone.Text,
                "42" to CodeTone.Number,
            ),
            tones,
        )
    }

    @Test
    fun `an apostrophe never colors the next line`() {
        val spans = highlightCode("don't\nval a", "kotlin")
        assertTrue(spans.any { it.tone == CodeTone.Keyword })
        // Every start is inside the text, also when it ends in the middle of something.
        highlightCode("/* open", "js").single().let { assertEquals(7, it.end) }
        highlightCode("\"open\\", "js").forEach { assertTrue(it.end <= 6) }
    }
}
