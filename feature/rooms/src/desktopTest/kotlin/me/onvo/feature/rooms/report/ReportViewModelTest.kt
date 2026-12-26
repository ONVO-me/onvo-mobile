package me.onvo.feature.rooms.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameReportTarget
import me.onvo.feature.rooms.report.ReportContract.Effect
import me.onvo.feature.rooms.report.ReportContract.Intent
import me.onvo.feature.rooms.support.FakeGames
import me.onvo.feature.rooms.support.ViewModelTest
import me.onvo.feature.rooms.support.broken
import me.onvo.feature.rooms.support.missing

class ReportViewModelTest : ViewModelTest() {
    private val games = FakeGames()
    private val room = GameReportTarget.Room("a", "1")

    private fun model() = ReportViewModel("a", "1", games).kept()

    @Test
    fun `a report needs words and stops at the limit`() = runTest(dispatcher) {
        val model = model()
        model.onIntent(Intent.Write("   "))
        model.onIntent(Intent.Send)
        runCurrent()
        assertTrue(games.reports.isEmpty())
        model.onIntent(Intent.Write("x".repeat(GameLimits.reportReason + 20)))
        assertEquals(GameLimits.reportReason, model.state.value.text.length)
        val effects = effectsOf(model)
        model.onIntent(Intent.Send)
        runCurrent()
        assertEquals(listOf<GameReportTarget>(room), games.reports)
        assertEquals(listOf<Effect>(Effect.Sent), effects)
    }

    @Test
    fun `the game answers for a room that is gone`() = runTest(dispatcher) {
        games.reportFailures += missing
        val model = model()
        model.onIntent(Intent.Write("Spam"))
        model.onIntent(Intent.Send)
        runCurrent()
        assertEquals(listOf(room, GameReportTarget.Page("a")), games.reports)
        assertFalse(model.state.value.hasFailed)
    }

    @Test
    fun `a failure keeps the words`() = runTest(dispatcher) {
        games.reportFailures += broken
        val model = model()
        model.onIntent(Intent.Write("Spam"))
        model.onIntent(Intent.Send)
        runCurrent()
        assertTrue(model.state.value.hasFailed)
        assertEquals("Spam", model.state.value.text)
        assertTrue(model.state.value.canSend)
    }
}
