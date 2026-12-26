package me.onvo.feature.agents

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentType
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.access.LinkLookup
import me.onvo.feature.agents.access.TargetKind
import me.onvo.feature.agents.list.AgentsEffect
import me.onvo.feature.agents.list.AgentsIntent
import me.onvo.feature.agents.list.AgentsViewModel
import me.onvo.feature.agents.list.End
import me.onvo.feature.agents.list.Way
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentChoice.Kind
import me.onvo.feature.agents.state.AgentGame
import me.onvo.feature.agents.state.AgentGames

@OptIn(ExperimentalCoroutinesApi::class)
class AgentsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val time = TestTime()
    private val owner = FakeOwner()
    private val games = FakeGames(listOf(AgentGame("reef", "Reef Run")), listOf(AgentGame("sky", "Sky High", isOnline = true)))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(agents: FakeAgents): AgentsViewModel {
        val board = AgentBoard(agents, flowOf("7"), CoroutineScope(dispatcher), time)
        return AgentsViewModel(board, AgentGames(games), owner, agents, time)
    }

    private fun AgentsViewModel.access(intent: AccessIntent) = onIntent(AgentsIntent.Access(intent))

    @Test
    fun `the first link asks for the screen lock and is a secret`() = runTest(dispatcher) {
        val agents = FakeAgents()
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        assertEquals(
            0,
            model.state.value.connected
                ?.size,
        )
        model.onIntent(AgentsIntent.ChooseAgent(AgentType.ChatGPT))
        model.onIntent(AgentsIntent.Hand(Way.Copy))
        assertEquals(1, owner.asked)
        val effect = assertIs<AgentsEffect.CopySecret>(model.effects.first())
        assertEquals(AgentType.ChatGPT, agents.linkedType)
        assertFalse(effect.isAgain)
        assertTrue("secret-ticket" in effect.message.text)
        assertFalse("secret-ticket" in effect.toString())
        assertFalse("secret-ticket" in model.state.value.toString())
        // The same message again needs neither a new link nor the lock.
        model.onIntent(AgentsIntent.Hand(Way.Share))
        assertIs<AgentsEffect.Share>(model.effects.first())
        assertEquals(1, agents.links.size)
        assertEquals(1, owner.asked)
    }

    @Test
    fun `nothing is made when the owner does not confirm`() {
        owner.answer = false
        val agents = FakeAgents()
        val model = model(agents)
        model.onIntent(AgentsIntent.Hand(Way.Copy))
        assertTrue(agents.links.isEmpty())
        assertNull(model.state.value.link.working)
        assertNull(model.state.value.link.problem)
    }

    @Test
    fun `a single project is chosen by itself and needs no lock`() {
        val agents = FakeAgents()
        val model = model(agents)
        model.access(AccessIntent.Choose(Kind.Game))
        model.access(AccessIntent.ChooseLife(AgentLife.Day))
        assertEquals("reef", model.state.value.access.choice.game)
        model.onIntent(AgentsIntent.Hand(Way.Copy))
        val consent = assertIs<AgentConsent.Custom>(agents.links.single().first)
        assertEquals("reef", consent.game)
        assertEquals(86_400, consent.expiresIn)
        assertTrue(consent.scopes.isNotEmpty())
        assertEquals(0, owner.asked)
    }

    @Test
    fun `the arrival of the agent closes the sheets`() = runTest(dispatcher) {
        val agents = FakeAgents(key("old"))
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        model.onIntent(AgentsIntent.Connect(true))
        agents.rows += pair("l1")
        model.onIntent(AgentsIntent.Hand(Way.Copy))
        assertIs<AgentsEffect.CopySecret>(model.effects.first())
        assertTrue(model.state.value.link.isWaiting)
        agents.rows = listOf(key("old"), key("l1"))
        model.onIntent(AgentsIntent.Refresh)
        assertFalse(model.state.value.isConnecting)
        assertFalse(model.state.value.link.isWaiting)
        assertEquals(AgentsEffect.Arrived, model.effects.first())
    }

    @Test
    fun `agents from before are no news`() = runTest(dispatcher) {
        val model = model(FakeAgents(key("a"), app("b")))
        model.onIntent(AgentsIntent.Refresh)
        model.onIntent(AgentsIntent.CopyAddress)
        assertEquals(AgentsEffect.Copy("https://api.example.com/v3/mcp"), model.effects.first())
        model.onIntent(AgentsIntent.Refresh)
        assertTrue(model.state.value.link.expectsApp)
    }

    @Test
    fun `the page watches only while it is seen`() = runTest(dispatcher) {
        val agents = FakeAgents()
        val model = model(agents)
        model.onIntent(AgentsIntent.Show)
        model.onIntent(AgentsIntent.Show)
        assertEquals(1, agents.loads)
        advanceTimeBy(61.seconds)
        assertEquals(2, agents.loads)
        model.onIntent(AgentsIntent.Hide)
        advanceTimeBy(300.seconds)
        assertEquals(2, agents.loads)
    }

    @Test
    fun `the list from before stays when a refresh fails`() {
        val agents = FakeAgents(key("a"))
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        agents.loadError = failure(0)
        model.onIntent(AgentsIntent.Refresh)
        assertEquals(
            1,
            model.state.value.connected
                ?.size,
        )
        assertEquals(AgentProblem.Offline, model.state.value.problem)
        agents.loadError = null
        model.onIntent(AgentsIntent.Refresh)
        assertNull(model.state.value.problem)
    }

    @Test
    fun `without any list the page says why`() {
        val agents = FakeAgents().apply { loadError = failure(503) }
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        assertNull(model.state.value.connected)
        assertNotNull(model.state.value.problem)
        assertFalse(model.state.value.isRefreshing)
    }

    @Test
    fun `an agent is disconnected after a question`() = runTest(dispatcher) {
        val agents = FakeAgents(key("a"), app("b"))
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        model.onIntent(AgentsIntent.Open("a"))
        assertEquals(
            End.Disconnect,
            model.state.value.details
                ?.end,
        )
        model.onIntent(AgentsIntent.AskToEnd(true))
        assertTrue(agents.revoked.isEmpty())
        model.onIntent(AgentsIntent.EndAccess)
        assertEquals(listOf("a" to false), agents.revoked)
        assertNull(model.state.value.details)
        assertEquals(AgentsEffect.Done("agents.end.disconnected"), model.effects.first())
        assertEquals(
            listOf("b"),
            model.state.value.connected
                ?.map { it.agent.id },
        )
    }

    @Test
    fun `a failed end keeps the details open and says why`() {
        val agents = FakeAgents(key("a"))
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        model.onIntent(AgentsIntent.Open("a"))
        agents.revokeError = failure(0)
        model.onIntent(AgentsIntent.EndAccess)
        assertEquals(
            AgentProblem.Offline,
            model.state.value.details
                ?.problem,
        )
        assertEquals(
            false,
            model.state.value.details
                ?.isEnding,
        )
    }

    @Test
    fun `details list what a limited agent may do`() {
        val scopes = catalog.building
        val agents =
            FakeAgents(
                AgentAccess("g", "Agent key", gameId = "reef", scopes = scopes, channel = AgentAccess.Channel.Key),
                key("full"),
            )
        val model = model(agents)
        model.onIntent(AgentsIntent.Refresh)
        model.onIntent(AgentsIntent.Open("g"))
        val shown =
            model.state.value.details!!
                .permissions
                .flatMap { it.second }
                .map { it.id }
        assertEquals(scopes.toSet(), shown.toSet())
        model.onIntent(AgentsIntent.Open("full"))
        assertTrue(
            model.state.value.details!!
                .permissions
                .isEmpty(),
        )
    }

    @Test
    fun `a full list says so, and another choice clears it`() {
        val agents = FakeAgents().apply { linkError = failure(409) }
        val model = model(agents)
        model.onIntent(AgentsIntent.Hand(Way.Copy))
        assertEquals(AgentProblem.Full, model.state.value.link.problem)
        model.access(AccessIntent.Choose(Kind.Read))
        assertNull(model.state.value.link.problem)
    }

    @Test
    fun `access put together by hand counts only after it was applied`() = runTest(dispatcher) {
        val model = model(FakeAgents())
        model.access(AccessIntent.Choose(Kind.Custom))
        assertNotNull(
            model.state.value.access.editor
                ?.limits,
        )
        assertEquals(Kind.Full, model.state.value.access.choice.kind)
        model.access(AccessIntent.CloseEditor)
        assertEquals(Kind.Full, model.state.value.access.choice.kind)

        model.access(AccessIntent.Choose(Kind.Custom))
        model.access(AccessIntent.Aim(TargetKind.Published))
        model.access(AccessIntent.TypeLink("https://onvo.me/games/sky"))
        model.access(AccessIntent.Apply)
        assertNotNull(model.state.value.access.editor, "a game is missing")
        advanceTimeBy(1.seconds)
        assertEquals(
            LinkLookup.Found,
            model.state.value.access.editor
                ?.lookup,
        )
        model.access(AccessIntent.TypeLink("nonsense nowhere"))
        assertNull(
            model.state.value.access.editor
                ?.limits
                ?.target
                ?.game,
        )
        advanceTimeBy(1.seconds)
        assertEquals(
            LinkLookup.NoAddress,
            model.state.value.access.editor
                ?.lookup,
        )
    }
}
