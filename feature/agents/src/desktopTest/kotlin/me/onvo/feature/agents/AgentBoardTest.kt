package me.onvo.feature.agents

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentWords
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.Ending
import me.onvo.feature.agents.state.Handed

class AgentBoardTest {
    private val time = TestTime()
    private val owner = MutableStateFlow<String?>("7")

    private fun TestScope.board(agents: FakeAgents) = AgentBoard(agents, owner, backgroundScope, time).also { runCurrent() }

    @Test
    fun oneMessageForOneLink() = runTest {
        val agents = FakeAgents()
        val board = board(agents)
        board.load()
        agents.rows = listOf(pair("l1"))
        val first = assertIs<Handed.Ready>(board.makeMessage(AgentConsent.Full()))
        assertFalse(first.isAgain)
        assertEquals("${AgentWords.CONNECT}\n\nhttps://api.example.com/mcp/pair#secret-ticket\n\n${AgentWords.RULES}", first.message.text)
        assertFalse("secret" in "$first ${board.state.value}")
        val again = assertIs<Handed.Ready>(board.makeMessage(AgentConsent.Full()))
        assertTrue(again.isAgain)
        assertEquals(first.message, again.message)
        assertEquals(listOf<Pair<AgentConsent, String?>>(AgentConsent.Full() to null), agents.links)
        runCurrent()
        assertEquals(1, board.state.value.pending.size)
    }

    @Test
    fun afterARestartTheSameAccessGetsANewLink() = runTest {
        val agents = FakeAgents(pair("old"))
        val board = board(agents)
        board.load()
        assertTrue(board.state.value.isWaiting)
        board.makeMessage(AgentConsent.Full())
        assertEquals(listOf<Pair<AgentConsent, String?>>(AgentConsent.Custom(listOf("games:read"), "reef", 7200) to "old"), agents.links)
    }

    @Test
    fun theAgentConnects() = runTest {
        val agents = FakeAgents(app("a"))
        val board = board(agents)
        board.load()
        assertEquals(0, board.state.value.arrivals)
        board.makeMessage(AgentConsent.Full())
        agents.rows = listOf(app("a"), key("l1"))
        board.load()
        assertEquals(Ending.Connected("l1"), board.state.value.ending)
        assertEquals(1, board.state.value.arrivals)
        assertNull(board.state.value.message)
        board.load()
        assertEquals(1, board.state.value.arrivals)
    }

    @Test
    fun anAgentThatConnectsAfterARestartArrivesToo() = runTest {
        val agents = FakeAgents(pair("l1"))
        val board = board(agents)
        board.load()
        agents.rows = listOf(key("l1"))
        board.load()
        assertEquals(Ending.Connected("l1"), board.state.value.ending)
        assertEquals(1, board.state.value.arrivals)
    }

    @Test
    fun agentsOfTheFirstListAreNoNews() = runTest {
        val board = board(FakeAgents(app("a"), app("b", "ChatGPT")))
        board.expectApp()
        board.load()
        assertEquals(0, board.state.value.arrivals)
        assertTrue(board.state.value.isWaiting)
    }

    @Test
    fun nothingStaysAfterSigningOut() = runTest {
        val agents = FakeAgents()
        val board = board(agents)
        board.load()
        board.makeMessage(AgentConsent.Full())
        runCurrent()
        agents.connections.value = LoadState.Idle
        owner.value = null
        runCurrent()
        val state = board.state.value
        assertNull(state.message)
        assertFalse(state.isWaiting)
        assertNull(state.agents.value)
        assertNull(state.catalog.value)
    }

    @Test
    fun theLinkRunsOut() = runTest {
        val board = board(FakeAgents())
        board.load()
        board.makeMessage(AgentConsent.Full())
        board.load()
        time.pass(601)
        board.load()
        assertEquals(Ending.Expired, board.state.value.ending)
        assertNull(board.state.value.message)
    }

    @Test
    fun anAppConnectsWithTheAddress() = runTest {
        val agents = FakeAgents()
        val board = board(agents)
        board.load()
        board.expectApp()
        assertTrue(board.state.value.isWaiting)
        agents.rows = listOf(app("x", "ChatGPT"))
        board.load()
        assertEquals(Ending.Connected("x"), board.state.value.ending)
        board.expectApp()
        time.pass(121)
        board.load()
        assertNull(board.state.value.appUntil)
        assertEquals(1, board.state.value.arrivals)
    }

    @Test
    fun anAgentStaysWhenItCannotBeDisconnected() = runTest {
        val agents = FakeAgents(app("a"))
        val board = board(agents)
        board.load()
        agents.revokeError = failure(500)
        assertIs<AppResult.Failure<*>>(board.disconnect("a"))
        assertEquals(1, board.state.value.connected.size)
        agents.revokeError = null
        assertIs<AppResult.Success<*>>(board.disconnect("a"))
        runCurrent()
        assertTrue(
            board.state.value.connected
                .isEmpty(),
        )
    }

    @Test
    fun cancelingALinkThatWasJustUsedKeepsTheAgent() = runTest {
        val agents = FakeAgents(pair("l1"))
        val board = board(agents)
        board.load()
        agents.revokeError = failure(404)
        agents.rows = listOf(key("l1"))
        assertIs<AppResult.Failure<*>>(board.cancelLink("l1"))
        assertEquals(
            listOf("l1"),
            board.state.value.connected
                .map { it.id },
        )
    }

    @Test
    fun itLooksCloselyOnlyWhileSomebodyWaits() = runTest {
        val agents = FakeAgents()
        val board = board(agents)
        val watch = launch { board.watch() }
        runCurrent()
        assertEquals(1, agents.loads)
        advanceTimeBy(30.seconds)
        assertEquals(1, agents.loads)
        board.expectApp()
        advanceTimeBy(7.1.seconds)
        assertEquals(3, agents.loads)
        watch.cancel()
        advanceTimeBy(60.seconds)
        assertEquals(3, agents.loads)
    }
}
