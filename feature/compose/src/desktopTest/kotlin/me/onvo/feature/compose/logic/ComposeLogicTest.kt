package me.onvo.feature.compose.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.feature.compose.post
import me.onvo.feature.compose.refusal

class ComposeLogicTest {
    private val address = "https://onvo.me/games/pixel-run"

    @Test
    fun `length counts like the server`() {
        // Every one of these is two units, although it is one character.
        assertEquals(PostSpace.Left(0), PostLength.space("\uD83D\uDE00".repeat(500)))
        assertEquals(PostSpace.Over(2), PostLength.space("\uD83D\uDE00".repeat(501)))
    }

    @Test
    fun `counter stays away until the end is near`() {
        assertEquals(PostSpace.Plenty, PostLength.space("a".repeat(879)))
        assertEquals(PostSpace.Left(120), PostLength.space("a".repeat(880)))
        // The spaces around a text are not sent.
        assertEquals(PostSpace.Plenty, PostLength.space(" ".repeat(1200)))
    }

    @Test
    fun `pasted game leaves the text`() {
        val card = assertNotNull(PastedCard.find("Try this ", "Try this $address"))
        assertEquals("pixel-run", card.ref.id)
        assertEquals("Try this", card.caption)
        assertEquals(address, card.address)
    }

    @Test
    fun `typed address waits for its end`() {
        assertNull(PastedCard.find(address.dropLast(1), address))
        assertNotNull(PastedCard.find(address, "$address "))
    }

    @Test
    fun `other addresses stay`() {
        assertNull(PastedCard.find("", "https://example.com/games/pixel-run"))
        assertNull(PastedCard.find("", "$address is great"))
        // Nobody else may open a private link through a post.
        assertNull(PastedCard.find("", "https://onvo.me/games/link_" + "a".repeat(40)))
    }

    @Test
    fun `refusals tell their reason`() {
        val room = SavedCard.Game(SavedGame(GameRef("g", GameShareKind.Room, room = "r")))
        val game = SavedCard.Game(SavedGame(GameRef("g")))
        val picture = SavedCard.Picture("a.jpg")
        assertEquals(PublishProblem.RoomGone, PublishProblem.of(refusal(409), room))
        assertEquals(PublishProblem.RoomGone, PublishProblem.of(refusal(422), room))
        assertEquals(PublishProblem.AttachmentGone, PublishProblem.of(refusal(404), game))
        assertEquals(PublishProblem.TooFast, PublishProblem.of(refusal(429), room))
        assertEquals(PublishProblem.UploadFailed, PublishProblem.of(refusal(400, "invalid_upload"), picture))
        assertEquals(PublishProblem.QuoteGone, PublishProblem.of(refusal(404), null, isQuote = true))
        assertEquals(PublishProblem.SignedOut, PublishProblem.of(refusal(401), null))
        assertEquals(PublishProblem.Other, PublishProblem.of(refusal(400), null))
        assertEquals(PublishProblem.StorageFull, PublishProblem.ofUpload(refusal(403)))
    }

    @Test
    fun `only the sent post is found`() {
        val now = Clock.System.now()
        val sent = SentPost("1", SavedPost("Hello "), now)
        assertEquals("p", sent.find(listOf(post("Hello", now)))?.postId)
        assertNull(sent.find(listOf(post("Hello there", now))))
        assertNull(sent.find(listOf(post("Hello", now - 1.hours))))
        assertNull(sent.find(listOf(post("Hello", now, quoting = "9"))))
        assertNull(SentPost("1", SavedPost("Hello", card = SavedCard.Picture("a.jpg")), now).find(listOf(post("Hello", now))))
    }

    @Test
    fun `a server that says no has not made the post`() {
        assertTrue(SentPost.mayHaveArrived(refusal(0)))
        assertTrue(SentPost.mayHaveArrived(refusal(502)))
        assertTrue(!SentPost.mayHaveArrived(refusal(503)))
        assertTrue(!SentPost.mayHaveArrived(refusal(409)))
    }

    @Test
    fun `a saved card is the same card again`() {
        val ref = GameRef("g", GameShareKind.Invite, 3, null, 1, "Pixel Run", "/a.png", "mia")
        assertEquals(ref, SavedGame(ref).ref)
        val pick = CatalogPick("7", "A", "2020", null, CatalogKind.Tv)
        assertEquals(pick, SavedCard.Catalog(pick).pick)
    }
}
