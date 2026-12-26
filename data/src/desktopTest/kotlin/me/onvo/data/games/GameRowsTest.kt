package me.onvo.data.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.rows
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShare
import me.onvo.domain.games.GameShareKind

class GameRowsTest {
    private fun read(text: String) = JsonRow(ApiJson.parseToJsonElement(text).jsonObject)

    private fun recorded(path: String): JsonRow = checkNotNull(read(fixture(path).body).row("data"))

    @Test
    fun everyRecordedCardIsRead() {
        val page = recorded("games/catalog")
        val games = page.list("items") { it.game() }
        assertEquals((page.json["items"] as List<*>).size, games.size)
        val first = games.first()
        assertEquals("last-turn", first.id)
        assertEquals(GameCategory.Racing, first.category)
        assertEquals("You", first.creatorProfile.displayName)
        assertNotNull(first.createdAt)
        assertNull(first.ratingAverage)
        assertTrue(first.images.size > 1)
    }

    @Test
    fun aGamePageHasItsNumbers() {
        val game = recorded("games/detail").game()
        assertEquals(2, game.publicRooms)
        assertEquals(7, game.playersOnline)
        assertEquals(GamePlayerOptions.RoomStart.Solo, game.player.roomStart)
        assertEquals(listOf(5, 0, 0, 0, 0), game.ratingDistribution?.toList())
        assertTrue(game.isSaved)
    }

    @Test
    fun aPrivateLinkSaysUnknownInsteadOfZero() {
        val game = recorded("games/live-link").game()
        assertTrue(game.isLink)
        assertNull(game.publicRooms)
        assertNull(game.playersOnline)
        assertNull(game.plays)
        assertNull(game.saved)
        assertNull(game.publishedAt)
    }

    @Test
    fun oneBrokenRowCostsNoOther() {
        val items = read("""{"items":[${row("a")},{"game":"b","version":1},null,7,${row("c", "\"plays\":\"many\"")}]}""")
        val games = items.list("items") { it.game() }
        assertEquals(listOf("a", "c"), games.map { it.id })
        assertNull(games.last().plays)
    }

    @Test
    fun fieldsOfNewerAndOlderServersHaveADefault() {
        val game =
            read(
                row("a", """"category":"cooking","player":{"layout":"cinema"},"rating_distribution":[1,2],"rating_count":null"""),
            ).game()
        assertEquals(GameCategory.Other, game.category)
        assertEquals(GamePlayerOptions(), game.player)
        assertEquals("en", game.manifest.defaultLocale)
        assertNull(game.ratingDistribution)
        assertEquals(0, game.ratingCount)
        assertEquals(1, game.minPlayers)
    }

    @Test
    fun translationsNeedATitle() {
        val game =
            read(
                row("a", """"translations":{"ar":{"title":"لعبة","description":"وصف"},"de":{"description":"x"},"fr":null}"""),
            ).game()
        assertEquals("لعبة", game.text("ar").title)
        assertEquals("a", game.text("de").title)
        assertEquals("a", game.text("fr").title)
    }

    @Test
    fun bothFormsOfAReleaseAreRead() {
        val new = assertIs<GamePackage.Delivery.Archive>(recorded("games/play-archive").gamePackage().delivery)
        assertEquals("index.html", new.files.first().path)
        assertEquals(4386, new.size)
        val old = recorded("games/play").gamePackage()
        assertIs<GamePackage.Delivery.Bundle>(old.delivery)
        // A key in a log would open the files.
        assertFalse(new.key in new.toString())
        assertFailsWith<IllegalArgumentException> { read(row("a")).gamePackage() }
    }

    @Test
    fun aCardInAPostBecomesAGame() {
        val media =
            """{"type":"game","id":"reef","title":"Reef","image":"https://x/1","subtitle":"studio",""" +
                """"meta":{"kind":"room","version":3,"shot":2,"room_id":"000045a4212cf8547bce"}}"""
        val ref = assertNotNull(read(media).gameRef())
        assertEquals(GameRef("reef", GameShareKind.Room, 3, "000045a4212cf8547bce", 2, "Reef", "https://x/1", "studio"), ref)
        assertNull(read("""{"type":"song","id":"1","meta":{}}""").gameRef())
        assertNull(read("""{"type":"game","id":"reef"}""").gameRef())
        assertEquals(GameShareKind.Game, read(media.replace("room\",\"v", "tournament\",\"v")).gameRef()?.kind)
    }

    @Test
    fun aSharedGameSendsNoEmptyFields() {
        // The server refuses fields it does not know and a room that is null.
        assertEquals("""{"type":"game","id":"reef","kind":"invite"}""", GameShare("reef", GameShareKind.Invite).json().toString())
        val room = GameShare("reef", GameShareKind.Room, "000045a4212cf8547bce", 1).json()
        assertEquals("""{"type":"game","id":"reef","kind":"room","room_id":"000045a4212cf8547bce","shot":1}""", room.toString())
    }

    @Test
    fun commentsKeepTheirIds() = runTest {
        val row = read("""{"items":[{"id":12,"body":"hi","username":"a","stars":9,"likes":null,"created_at":"nonsense"},{"id":13}]}""")
        val comment = row.list("items") { it.gameComment() }.single()
        assertEquals("12", comment.id)
        assertNull(comment.stars)
        assertNull(comment.createdAt)
        assertEquals(1, (recorded("games/comments").json["items"] as List<*>).filterIsInstance<JsonObject>().rows { it.gameComment() }.size)
    }
}
