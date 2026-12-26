package me.onvo.feature.studio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLink
import me.onvo.domain.agents.AgentType
import me.onvo.domain.build.AgentBriefing
import me.onvo.feature.studio.handoff.Handoff
import me.onvo.feature.studio.handoff.HandoffEffect
import me.onvo.feature.studio.handoff.HandoffIntent
import me.onvo.feature.studio.handoff.HandoffStage
import me.onvo.feature.studio.handoff.HandoffViewModel

@OptIn(ExperimentalCoroutinesApi::class)
internal class HandoffViewModelTest : ViewModelTest() {
    private val agents = FakeAgents()
    private val builds = FakeBuilds()
    private var time = now
    private val clock =
        object : Clock {
            override fun now() = time
        }
    private val link = AgentLink("a1", "https://agents.example/connect#ticket", now + 10.minutes)
    private val connected =
        AgentAccess(
            id = "a1",
            label = "Agent",
            gameId = "night_run",
            scopes = listOf("games:stage", "games:register"),
            channel = AgentAccess.Channel.Key,
        )

    private fun model() =
        HandoffViewModel(Handoff(AgentBriefing("night_run", false, "A calm game")), agents, builds, clock, "https://site.example")

    @Test
    fun `the first copy makes one link for this game only`() = runTest(dispatcher) {
        agents.link = AppResult.success(link)
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        model.onIntent(HandoffIntent.ChooseAgent(AgentType.Claude))
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        val copy = assertIs<HandoffEffect.Copy>(effects.single())
        assertEquals(AgentType.Claude, agents.linkedType)
        assertTrue(link.url in copy.text && "A calm game" in copy.text)
        assertEquals(link.pendingUntil, copy.until)
        assertEquals("night_run", assertIs<AgentConsent.Custom>(agents.links.single().first).game)
        assertEquals(HandoffStage.Waiting, model.state.value.stage)
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        assertEquals(1, agents.links.size)
    }

    @Test
    fun `the state never holds the link`() = runTest(dispatcher) {
        agents.link = AppResult.success(link)
        val model = model()
        advanceUntilIdle()
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        assertFalse("ticket" in model.state.value.toString())
        assertFalse("ticket" in model.state.value.instructions)
    }

    @Test
    fun `a link that is over asks for a new one`() = runTest(dispatcher) {
        agents.link = AppResult.success(link)
        val model = model()
        advanceUntilIdle()
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        time = now + 11.minutes
        model.onIntent(HandoffIntent.Watch(true))
        advanceTimeBy(100)
        assertEquals(HandoffStage.Expired, model.state.value.stage)
        model.onIntent(HandoffIntent.Watch(false))
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        assertNull(agents.links.last().second)
    }

    @Test
    fun `an agent that connects and builds is noticed`() = runTest(dispatcher) {
        agents.link = AppResult.success(link)
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        model.onIntent(HandoffIntent.Copy)
        advanceUntilIdle()
        agents.list = AppResult.success(listOf(connected))
        model.onIntent(HandoffIntent.Watch(true))
        advanceTimeBy(100)
        assertEquals(HandoffStage.Connected, model.state.value.stage)
        assertTrue(model.state.value.hasBrief)
        builds.versions.emit(2)
        advanceTimeBy(100)
        assertEquals(2, model.state.value.arrived)
        assertEquals(listOf(HandoffEffect.Connected, HandoffEffect.Arrived), effects.drop(1))
        model.onIntent(HandoffIntent.Watch(false))
    }

    @Test
    fun `without a connection it can be tried again`() = runTest(dispatcher) {
        agents.list = AppResult.failure(offline)
        val model = model()
        advanceUntilIdle()
        assertEquals(HandoffStage.Failed, model.state.value.stage)
        agents.list = AppResult.success(emptyList())
        model.onIntent(HandoffIntent.Retry)
        advanceUntilIdle()
        assertEquals(HandoffStage.Start, model.state.value.stage)
    }
}
