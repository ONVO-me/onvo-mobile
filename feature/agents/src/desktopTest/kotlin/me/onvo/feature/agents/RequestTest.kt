package me.onvo.feature.agents

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentRequest
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.approve.ApprovalEffect
import me.onvo.feature.agents.approve.ApprovalIntent
import me.onvo.feature.agents.approve.ApprovalState.Step
import me.onvo.feature.agents.approve.ApprovalViewModel
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentChoice.Kind
import me.onvo.feature.agents.state.AgentGames

@OptIn(ExperimentalCoroutinesApi::class)
class RequestTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val owner = FakeOwner()
    private val agents = FakeAgents()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val board by lazy { AgentBoard(agents, flowOf("7"), CoroutineScope(dispatcher), TestTime()) }

    private fun model() = ApprovalViewModel("r1", agents, board, AgentGames(FakeGames()), FakeSession(), owner)

    @Test
    fun `nothing is chosen for the person`() {
        val model = model()
        assertIs<Step.Question>(model.state.value.step)
        assertNull(model.state.value.access.choice.kind)
        assertFalse(model.state.value.canAllow)
        model.onIntent(ApprovalIntent.Allow)
        assertTrue(agents.answers.isEmpty())
    }

    @Test
    fun `full access asks for the screen lock`() = runTest(dispatcher) {
        val model = model()
        model.onIntent(ApprovalIntent.Access(AccessIntent.Choose(Kind.Full)))
        owner.answer = false
        model.onIntent(ApprovalIntent.Allow)
        assertTrue(agents.answers.isEmpty())
        assertTrue(model.state.value.canAllow)
        owner.answer = true
        model.onIntent(ApprovalIntent.Allow)
        assertEquals(1, agents.answers.size)
        assertEquals(ApprovalEffect.Answered("https://claude.ai/api/mcp/callback?code=1", true), model.effects.first())
        // The app connects within a moment, and the list watches for it.
        assertTrue(board.state.value.isWaiting)
    }

    @Test
    fun `an answer that leads elsewhere is never opened`() = runTest(dispatcher) {
        for (url in listOf("https://claude.ai.evil.example/x", "https://claude.ai@evil.example/", "http://claude.ai/x", "intent://x")) {
            agents.answered = AppResult.Success(url)
            val model = model()
            model.onIntent(ApprovalIntent.Refuse)
            assertEquals(ApprovalEffect.Answered(null, false), model.effects.first(), url)
        }
        assertTrue(agents.answers.all { it == null })
        assertEquals(0, owner.asked)
    }

    @Test
    fun `requests of a computer or of strangers can not be answered here`() {
        agents.asked = AppResult.Success(AgentRequest("Codex", "localhost", isLocal = true))
        assertEquals(Step.OnComputer, model().state.value.step)
        agents.asked = AppResult.Success(AgentRequest("Claude", "evil.example", isLocal = false))
        val model = model()
        assertEquals(Step.Elsewhere, model.state.value.step)
        model.onIntent(ApprovalIntent.Refuse)
        assertTrue(agents.answers.isEmpty())
    }

    @Test
    fun `a request can run out before and after the answer`() {
        agents.asked = failure(404)
        assertEquals(Step.Expired, model().state.value.step)
        agents.asked = AppResult.Success(AgentRequest("Claude", "claude.ai", false))
        agents.answered = failure(404)
        val model = model()
        model.onIntent(ApprovalIntent.Refuse)
        assertEquals(Step.Expired, model.state.value.step)
    }

    @Test
    fun `without a network the question can be asked again`() {
        agents.asked = failure(0)
        val model = model()
        assertEquals(Step.Failed(AgentProblem.Offline), model.state.value.step)
        agents.asked = AppResult.Success(AgentRequest("Claude", "claude.ai", false))
        model.onIntent(ApprovalIntent.Retry)
        assertIs<Step.Question>(model.state.value.step)
    }
}
