package me.onvo.domain.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

internal fun testGame(
    id: String = "reef",
    version: Int = 3,
    manifest: GameManifest = GameManifest(title = "Reef"),
) = Game(id = id, version = version, manifest = manifest, creator = "studio", creatorProfile = GameCreator("53"))

class GameTest {
    private val link = "link_" + "a".repeat(40)

    @Test
    fun aVoteIsCountedLikeTheServerDoesIt() {
        val game = testGame().copy(ratingDistribution = persistentListOf(1, 0, 0, 0, 1), ratingCount = 2, ratingAverage = 3.0)
        assertEquals(3.7, game.replaceVote(null, 5).ratingAverage)
        assertEquals(3.0, game.replaceVote(5, 5).ratingAverage)
        assertEquals(1.0, game.replaceVote(5, null).ratingAverage)
        // Half a tenth goes up: 4.25 is 4.3.
        val quarter = game.copy(ratingDistribution = persistentListOf(1, 3, 0, 0, 0)).replaceVote(null, null)
        assertEquals(4.3, quarter.ratingAverage)
        val none = game.copy(ratingDistribution = persistentListOf(1, 0, 0, 0, 0)).replaceVote(5, null)
        assertNull(none.ratingAverage)
        assertEquals(0, none.ratingCount)
        // Without the bars nobody can tell the new average.
        assertEquals(testGame(), testGame().replaceVote(null, 5))
    }

    @Test
    fun guestsPlayLinksAndGamesWithRooms() {
        val solo = GameManifest(title = "Solo", online = false, guests = true)
        assertFalse(testGame(manifest = solo).allowsGuests)
        assertTrue(testGame(id = link, manifest = solo).allowsGuests)
        assertTrue(testGame().allowsGuests)
        assertFalse(testGame(manifest = GameManifest(title = "Members", guests = false)).allowsGuests)
    }

    @Test
    fun aGameSpeaksTheLanguageOfTheApp() {
        val manifest = GameManifest(title = "Reef", translations = persistentMapOf("ar" to GameText("الشعاب", "")))
        assertEquals("الشعاب", testGame(manifest = manifest).text("ar").title)
        assertEquals("Reef", testGame(manifest = manifest).text("de").title)
    }

    @Test
    fun idsAreChecked() {
        assertTrue(GameID.isLink(link))
        for (id in listOf("link_abc", link.uppercase(), link + "a", "link_" + "g".repeat(40))) assertFalse(GameID.isLink(id), id)
        for (id in listOf("reef", "9-lives", "a_b", "a".repeat(63))) assertTrue(GameID.isValid(id), id)
        for (id in listOf("", "-a", "A", "a b", "a/b", "a".repeat(64), "é")) assertFalse(GameID.isValid(id), id)
        assertTrue(GameID.isRoom("000045a4212cf8547bce"))
        assertFalse(GameID.isRoom("000045A4212CF8547BCE"))
    }

    @Test
    fun aNewIdComesFromTheTitle() {
        assertEquals("creme-brulee-2-x", GameID.new("  Crème  Brûlée 2! ", suffix = "x"))
        assertEquals("game-x", GameID.new("لعبة", suffix = "x"))
        assertTrue(GameID.isValid(GameID.new("a very long title ".repeat(9))))
    }
}
