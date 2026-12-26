package me.onvo.feature.compose.story

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoryLogicTest {
    @Test
    fun `a photo fills the frame from its middle`() {
        val wide = Framing(photo = 16f / 9, frame = 9f / 16)
        val part = wide.middle
        assertEquals(1f, part.height)
        assertEquals(0.5f, part.left + part.width / 2, 0.001f)
        // The part has the shape of the frame.
        assertEquals(9f / 16, part.width * 16 / 9 / part.height, 0.001f)
    }

    @Test
    fun `no empty edge comes into the frame`() {
        val framing = Framing(1f, 9f / 16)
        val far = framing.panned(framing.middle, dx = -10f, dy = 3f)
        assertEquals(1f, far.left + far.width, 0.001f)
        assertEquals(0f, far.top)
        assertEquals(framing.middle, framing.zoomed(framing.zoomed(framing.middle, 3f), 0.01f))
    }

    @Test
    fun `the point under the fingers stays there`() {
        val framing = Framing(1f, 9f / 16)
        val before = framing.zoomed(framing.middle, 2f)
        val after = framing.zoomed(before, 1.5f, atX = 0.3f, atY = 0.6f)
        assertEquals(before.left + before.width * 0.3f, after.left + after.width * 0.3f, 0.001f)
        assertEquals(before.top + before.height * 0.6f, after.top + after.height * 0.6f, 0.001f)
    }

    @Test
    fun `the first photo takes the words over`() {
        val roll = StoryRoll().add(listOf(StoryPhoto("a"), StoryPhoto("b")), caption = "Hi")
        assertEquals(listOf("Hi", ""), roll.photos.map { it.caption })
        assertEquals("a", roll.selected)
        assertEquals("b", roll.remove("a").selected)
        assertNull(roll.remove("a").remove("b").selected)
        assertEquals(listOf("b", "a"), roll.move("a", 1).photos.map { it.id })
    }

    @Test
    fun `names and links of stickers go into the caption once`() {
        assertEquals("Hi @mia\nhttps://a.com", StoryWords.joined(" Hi @mia ", listOf("@mia", "https://a.com")))
        assertNull(StoryWords.joined("  "))
        assertEquals(300 - 6, StoryWords.left("Hi", listOf("abc")))
    }

    @Test
    fun `thumbnails follow the finger in both directions`() {
        val english = StoryStrip(3, isRightToLeft = false)
        val arabic = StoryStrip(3, isRightToLeft = true)
        assertEquals(0f, english.left(0))
        assertEquals(english.left(2), arabic.left(0))
        assertEquals(2, english.place(1000f))
        assertEquals(0, arabic.place(1000f))
        for (place in 0..2) assertEquals(place, arabic.place(arabic.left(place)))
    }

    @Test
    fun `stickers stay on the picture and snap to upright`() {
        val sticker = Sticker(kind = Sticker.Kind.Text, text = "Hi")
        assertEquals(1f, sticker.moved(5f, 0f).x)
        assertEquals(Sticker.LARGEST, sticker.resized(100f).scale)
        assertEquals(0f, sticker.turned(-2f).shownRotation.mod(360f))
        assertEquals(20f, sticker.turned(20f).shownRotation)
    }

    @Test
    fun `what is touched lies on top`() {
        val a = Sticker("a", Sticker.Kind.Text, "a")
        val b = Sticker("b", Sticker.Kind.Mention, "mia")
        val decor = StoryDecor().with(a).with(b)
        assertEquals(listOf("b", "a"), decor.raised("a").stickers.map { it.id })
        assertEquals(listOf("@mia"), decor.mentions)
        assertTrue(decor.without("a").without("b").isEmpty)
    }

    @Test
    fun `only real web addresses are links`() {
        assertEquals("https://example.com/a", StoryLinks.address(" example.com/a "))
        assertEquals("http://example.com", StoryLinks.address("http://example.com"))
        assertEquals("example.com/a", StoryLinks.title("https://www.example.com/a/?b=c"))
        for (bad in listOf("", "hello", "javascript:alert(1)", "intent://x.com", "https://onvo.me@evil.com", "a b.com")) {
            assertNull(StoryLinks.address(bad), bad)
        }
    }
}
