package me.onvo.core.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ContentLinksTest {
    private fun shown(text: String) = ContentLinks.find(text).map { text.substring(it.start, it.end) }

    private fun url(text: String) = assertIs<ContentLink.Web>(ContentLinks.find(text).single()).url

    @Test
    fun mentions() {
        assertEquals(listOf("@Player_1", "@two"), shown("Hey @Player_1, and (@two)!"))
        assertEquals("player_1", assertIs<ContentLink.Mention>(ContentLinks.find("@Player_1").single()).username)
        assertEquals(listOf("@onvo"), shown("شكرًا @onvo، رائع"))
        // A mail address, one letter, a word that goes on and a name that is too long.
        for (text in listOf("me@example.test", "@a", "@nameé", "@@name", "@" + "a".repeat(31))) assertEquals(emptyList(), shown(text), text)
    }

    @Test
    fun hashtags() {
        assertEquals(listOf("#onvo", "#ألعاب_جماعية"), shown("#onvo و #ألعاب_جماعية!"))
        assertEquals(listOf("#مُدهش"), shown("هذا #مُدهش"))
        for (text in listOf("#1", "a#b", "##x", "&#x27;", "# no")) assertEquals(emptyList(), shown(text), text)
    }

    @Test
    fun addresses() {
        assertEquals("https://example.com/a?b=1", url("See https://example.com/a?b=1."))
        assertEquals("https://example.com/a_(b)", url("(https://example.com/a_(b))"))
        assertEquals("https://example.com", url("انظر example.com؟"))
        assertEquals("https://www.example.co.uk/x", url("www.example.co.uk/x"))
        assertEquals("http://localhost:3000/x", url("http://localhost:3000/x"))
        // A missing space, a version, a file, a mail address and other schemes.
        for (text in listOf("Done.Next", "1.2.3", "main.kt", "a@example.com", "javascript:alert(1)", "https://", "etc.")) {
            assertEquals(emptyList(), shown(text), text)
        }
    }

    @Test
    fun `a name inside an address belongs to the address`() {
        assertEquals(listOf("https://example.com/@name#part"), shown("https://example.com/@name#part"))
    }

    @Test
    fun games() {
        val game = assertIs<ContentLink.Game>(ContentLinks.find("Play https://onvo.me/games/mosslight?invite=1 now").single())
        assertEquals("mosslight", game.game)
        assertEquals("https://onvo.me/games/mosslight?invite=1", game.url)
        assertEquals("link_0af3", ContentLinks.gameOf("https://www.onvo.me/games/link_0af3"))
        for (url in listOf(
            "https://onvo.me/games",
            "https://onvo.me/player",
            "https://onvo.me.evil.test/games/x",
            "https://evil.test/games/x",
            "https://onvo.me@evil.test/games/x",
            "https://onvo.me:8080/games/x",
            "https://onvo.me/games/../x",
        )) {
            assertNull(ContentLinks.gameOf(url), url)
        }
    }

    @Test
    fun `links come in reading order`() {
        assertEquals(listOf("@one", "#two", "three.com", "@four"), shown("@one #two three.com @four"))
    }
}
