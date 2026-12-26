package me.onvo.shared.cards.picker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameLimits

class GameSearchTest {
    private val site = GameAddress.SITE
    private val room = "0f".repeat(10)

    @Test
    fun `every address of a game names it`() {
        for (path in listOf("games/mosslight", "games/mosslight?invite=1", "games/mosslight?createRoom=1", "games/mosslight/rooms/$room")) {
            assertEquals("mosslight", GameSearch.linkedGame(" $site/$path "), path)
        }
        assertNull(GameSearch.linkedGame("mosslight"))
        assertNull(GameSearch.linkedGame("https://example.com/games/mosslight"))
    }

    @Test
    fun `a long address is not cut`() {
        val address = "$site/games/" + "a".repeat(60) + "/rooms/" + room
        assertEquals(address, GameSearch.typed(address))
        assertEquals(GameLimits.search, GameSearch.typed("b".repeat(200)).length)
    }
}
