package me.onvo.domain.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharingTest {
    private val room = "000045a4212cf8547bce"
    private val link = "link_" + "a".repeat(40)

    @Test
    fun everyAddressIsReadBack() {
        val all =
            listOf(
                GameAddress.Page("reef"),
                GameAddress.Page("reef", isInvite = true),
                GameAddress.Play("reef"),
                GameAddress.Play(link),
                GameAddress.Room("reef", room),
                GameAddress.Room(link, room),
            )
        for (address in all) assertEquals(address, GameAddress.parse(address.url()), address.url())
    }

    @Test
    fun onlyOurAddressesAreGames() {
        val foreign =
            listOf(
                "https://onvo.me.evil.test/games/reef",
                "https://evil.test/games/reef",
                "https://onvo.me@evil.test/games/reef",
                "https://user@onvo.me/games/reef",
                "https://onvo.me:8443/games/reef",
                "https://onvo.me\\@evil.test/games/reef",
                "javascript://onvo.me/games/reef",
                "http://onvo.me/games/reef",
                "https://onvo.me/games/../users/reef",
                "https://onvo.me/games/library",
                "https://onvo.me/games/REEF",
                "https://onvo.me/games/reef/preview/3",
                "https://onvo.me/games/reef/rooms/nothex",
                "https://onvo.me/reef",
                "reef",
            )
        for (url in foreign) assertNull(GameAddress.parse(url), url)
        assertEquals(GameAddress.Page("reef"), GameAddress.parse("https://www.onvo.me/games/reef/?ref=x#top"))
        assertEquals(GameAddress.Page("reef"), GameAddress.parse("http://127.0.0.1:39805/games/reef", site = "http://127.0.0.1:39805"))
    }

    @Test
    fun aPastedAddressIsTheLastWord() {
        val pasted = assertIs<PastedGame.Trailing>(PastedGame.trailing("Join us\nhttps://onvo.me/games/reef/rooms/$room "))
        assertEquals("Join us", pasted.caption)
        assertEquals(GameShare("reef", GameShareKind.Room, room), pasted.game.share)
        assertNull(PastedGame.trailing("https://onvo.me/games/reef is great"))
        // The server takes no card of a private game, so its address has to stay.
        assertNull(assertIs<PastedGame.Trailing>(PastedGame.trailing("https://onvo.me/games/share/$link")).game.share)
    }

    @Test
    fun aStoreGameIsSharedAsACard() {
        val plan = SharePlan("reef", isMultiplayer = true)
        assertEquals(GameShareKind.Invite, plan.kind)
        assertEquals(GameShareKind.Game, plan.copy(wantsInvite = false).kind)
        assertEquals(GameShareKind.Game, plan.copy(isMultiplayer = false).kind)
        assertEquals("hello", plan.text(" hello ", limit = 100))
    }

    @Test
    fun roomsNobodyCanEnterTravelAsText() {
        val open = SharePlan.RoomFacts(room, isListed = true)
        val plan = SharePlan("reef", isMultiplayer = true, room = open)
        assertTrue(plan.takesCard)
        for (facts in listOf(
            open.copy(isListed = null),
            open.copy(isListed = false),
            open.copy(isLocked = true),
            open.copy(isFull = true),
        )) {
            val text = plan.copy(room = facts).text("Come", limit = 100)
            assertEquals("Come\nhttps://onvo.me/games/reef/rooms/$room", text)
        }
    }

    @Test
    fun aLongMessageNeverCutsTheAddress() {
        val plan = SharePlan(link, isMultiplayer = true)
        val text = plan.text("x".repeat(500), limit = 120)
        assertEquals(120, text.length)
        assertTrue(text.endsWith("https://onvo.me/games/share/$link"))
        assertEquals(plan.address(), plan.text("", limit = 120))
        assertEquals(SharePlan.Note.LinkOnly, plan.note)
    }

    @Test
    fun theMostImportantNoteComesFirst() {
        val facts = SharePlan.RoomFacts(room, isListed = false, isLocked = true, isFull = true, requiresCode = true, isMine = true)
        val plan = SharePlan("reef", isMultiplayer = true, room = facts)
        assertEquals(SharePlan.Note.Locked, plan.note)
        assertEquals(SharePlan.Note.Full, plan.copy(room = facts.copy(isLocked = false)).note)
        assertEquals(SharePlan.Note.Unlisted, plan.copy(room = facts.copy(isLocked = false, isFull = false)).note)
        assertEquals(SharePlan.Note.Code, plan.copy(room = SharePlan.RoomFacts(room, isListed = true, requiresCode = true)).note)
    }

    @Test
    fun namesInACommentAreFound() {
        assertEquals(listOf("maya", "leo_1"), GameMentions.find("@maya and @leo_1, not a@b.test or @x").map { it.username })
        val typing = assertIs<GameMentions.Typing>(GameMentions.typing("hi @ma there", cursor = 6))
        assertEquals("ma", typing.query)
        assertEquals("hi @maya there" to 9, GameMentions.insert("hi @ma there", typing, "maya"))
        assertNull(GameMentions.typing("mail a@b", cursor = 8))
        assertNull(GameMentions.typing("hi", cursor = 9))
    }
}
