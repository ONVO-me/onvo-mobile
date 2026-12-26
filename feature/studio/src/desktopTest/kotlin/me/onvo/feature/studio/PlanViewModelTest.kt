package me.onvo.feature.studio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.session.SessionState
import me.onvo.feature.studio.plan.IdeaPreset
import me.onvo.feature.studio.plan.PlanEffect
import me.onvo.feature.studio.plan.PlanIntent
import me.onvo.feature.studio.plan.PlanStep
import me.onvo.feature.studio.plan.PlanViewModel
import me.onvo.feature.studio.plan.ReferenceState

@OptIn(ExperimentalCoroutinesApi::class)
internal class PlanViewModelTest : ViewModelTest() {
    private val builds = FakeBuilds()
    private val games = FakeGames()
    private val session = FakeSession()

    private fun model() = PlanViewModel(builds, games, session)

    @Test
    fun `an idea is written down once shortly after the last letter`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Type("A ca"))
        advanceTimeBy(200)
        model.onIntent(PlanIntent.Type("A calm game"))
        advanceUntilIdle()
        assertEquals(listOf("A calm game"), builds.saved.map { it.idea })
    }

    @Test
    fun `leaving the app writes at once`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Type("Snake"))
        model.onIntent(PlanIntent.KeepNow)
        testScheduler.runCurrent()
        assertEquals("Snake", builds.saved.single().idea)
    }

    @Test
    fun `a plan from last time comes back`() = runTest(dispatcher) {
        builds.plan = BuildRepository.SavedPlan(GamePlan(idea = "Racing"), byteArrayOf(1))
        val model = model()
        advanceUntilIdle()
        assertEquals("Racing", model.state.value.plan.idea)
        assertNotNull(model.state.value.picture)
        assertTrue(model.state.value.isLoaded)
    }

    @Test
    fun `the plan of a guest goes with them into the account`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Type("Tower"))
        session.state.value = member()
        advanceUntilIdle()
        assertEquals("Tower", model.state.value.plan.idea)
        assertEquals("Tower", builds.saved.last().idea)
    }

    @Test
    fun `nothing stays after signing out`() = runTest(dispatcher) {
        session.state.value = member()
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Type("Secret"))
        session.state.value = SessionState.SignedOut
        advanceUntilIdle()
        assertEquals("", model.state.value.plan.idea)
        assertTrue(builds.saved.isEmpty())
    }

    @Test
    fun `the dice only write over their own ideas`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Choose(IdeaPreset.entries.first()))
        assertTrue(model.state.value.canRoll)
        model.onIntent(PlanIntent.Type(model.state.value.plan.idea + " with cats"))
        assertNull(model.state.value.preset)
        assertFalse(model.state.value.canRoll)
    }

    @Test
    fun `the questions lead to the brief and are remembered`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        model.onIntent(PlanIntent.Type("Tower"))
        model.onIntent(PlanIntent.Open)
        repeat(PlanStep.all.size - 1) { model.onIntent(PlanIntent.Next) }
        assertEquals(PlanStep.Brief, model.state.value.step)
        model.onIntent(PlanIntent.Close)
        model.onIntent(PlanIntent.Open)
        assertEquals(PlanStep.Brief, model.state.value.step)
    }

    @Test
    fun `a private game can not be remixed`() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        model.onIntent(PlanIntent.Remix(GamePlan.Reference("link_" + "a".repeat(40))))
        advanceUntilIdle()
        assertIs<PlanEffect.Toast>(effects.single())
        assertNull(model.state.value.plan.reference)
    }

    @Test
    fun `a game that left the Store is marked and not sent`() = runTest(dispatcher) {
        games.answer = AppResult.failure(AppError.Network.ClientError(404, "gone"))
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        model.onIntent(PlanIntent.Type("Faster"))
        model.onIntent(PlanIntent.Remix(GamePlan.Reference("night_run")))
        advanceUntilIdle()
        assertEquals(ReferenceState.Missing, model.state.value.reference)
        model.onIntent(PlanIntent.Send)
        advanceUntilIdle()
        assertNull(assertIs<PlanEffect.HandOver>(effects.last()).briefing.reference)
    }

    @Test
    fun `a second try makes the same draft and no second one`() = runTest(dispatcher) {
        session.state.value = member()
        builds.createAnswer = offline
        val model = model()
        advanceUntilIdle()
        val effects = collected(model.effects)
        model.onIntent(PlanIntent.Type("Tower"))
        model.onIntent(PlanIntent.Open)
        model.onIntent(PlanIntent.Draft)
        advanceUntilIdle()
        assertNotNull(model.state.value.problem)
        assertNotNull(model.state.value.step)
        builds.createAnswer = null
        model.onIntent(PlanIntent.Draft)
        advanceUntilIdle()
        assertEquals(
            1,
            builds.created
                .map { it.id }
                .distinct()
                .size,
        )
        assertIs<PlanEffect.OpenProject>(effects.last())
        assertNull(model.state.value.step)
        model.onIntent(PlanIntent.Draft)
        advanceUntilIdle()
        assertEquals(2, builds.created.size)
    }
}
