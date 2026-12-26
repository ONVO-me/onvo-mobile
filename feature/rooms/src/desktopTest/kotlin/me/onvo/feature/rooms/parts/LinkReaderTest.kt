package me.onvo.feature.rooms.parts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.domain.games.GameAddress
import me.onvo.feature.rooms.support.FakeGames
import me.onvo.feature.rooms.support.RoomSamples.plain
import me.onvo.feature.rooms.support.broken

class LinkReaderTest {
    private val games = FakeGames()
    private val opened = mutableListOf<Pair<String, String>>()

    private fun TestScope.result(text: String): LinkState.Result {
        val reader = LinkReader(this, games) { game, room -> opened += game to room }
        reader.type(text)
        advanceUntilIdle()
        return reader.state.value.result
    }

    @Test
    fun `a private game can be hosted from its link`() = runTest {
        val id = "link_" + "0a".repeat(20)
        games.hidden[id] = plain(id)
        assertEquals(id, assertIs<LinkState.Result.Found>(result(" ${GameAddress.Page(id).url()} ")).game.id)
    }

    @Test
    fun `an invitation opens its room and leaves the field empty`() = runTest {
        val room = "0123456789abcdef0123"
        assertEquals(LinkState.Result.Empty, result(GameAddress.Room("moss", room).url()))
        assertEquals(listOf("moss" to room), opened)
    }

    @Test
    fun `other addresses and unknown games are said to be wrong`() = runTest {
        assertEquals(LinkState.Result.Invalid, result("https://example.org/games/moss"))
        assertEquals(LinkState.Result.Invalid, result(GameAddress.Page("moss").url()))
    }

    @Test
    fun `a service that is away says nothing about the link`() = runTest {
        games.failure = broken
        assertEquals(LinkState.Result.Failed, result(GameAddress.Page("moss").url()))
    }

    @Test
    fun `a game for one has no rooms`() = runTest {
        games.hidden["one"] = plain("one", capacity = 1, online = false)
        assertEquals(LinkState.Result.Solo, result(GameAddress.Page("one").url()))
    }
}
