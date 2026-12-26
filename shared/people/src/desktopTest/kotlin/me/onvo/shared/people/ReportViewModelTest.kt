package me.onvo.shared.people

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.reports.ReportTarget
import me.onvo.domain.reports.ReportsRepository
import me.onvo.shared.people.report.ReportEffect
import me.onvo.shared.people.report.ReportIntent
import me.onvo.shared.people.report.ReportSubject
import me.onvo.shared.people.report.ReportViewModel
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {
    private class FakeReports : ReportsRepository {
        val sent = mutableListOf<String>()
        var answer: EmptyResult<AppError> = AppResult.success(Unit)

        override suspend fun submit(
            target: ReportTarget,
            targetId: String,
            reason: ReportReason,
            note: String?,
        ): EmptyResult<AppError> {
            sent += "${target.wire} $targetId ${reason.wire} $note"
            return answer
        }
    }

    private val maya = Author("1", "maya", "Maya")
    private val reports = FakeReports()
    private val games = mutableListOf<String>()
    private val follows = FakeFollows()

    private fun model(
        subject: ReportSubject,
        author: Author? = null,
    ) = ReportViewModel(
        subject,
        author,
        reports,
        reportGame = { target, reason ->
            games += "$target $reason"
            AppResult.success(Unit)
        },
        FakePeople(listOf(Profile(maya))),
        follows,
        FakeSession(Author("me", "me")),
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun nothingIsSentWithoutAReason() = runTest {
        val model = model(ReportSubject.Post("p1"), maya)
        model.onIntent(ReportIntent.Submit)
        assertEquals(emptyList(), reports.sent)
        model.onIntent(ReportIntent.Choose(ReportReason.Spam))
        model.onIntent(ReportIntent.Write("  "))
        model.onIntent(ReportIntent.Submit)
        assertEquals(listOf("post p1 spam null"), reports.sent)
        assertEquals(ReportEffect.Sent(null), model.effects.first())
        assertEquals(emptyList(), follows.sent, "blocking is only a choice")
    }

    @Test
    fun aPersonIsAskedForTwiceAndCanBeBlockedWithIt() = runTest {
        val model = model(ReportSubject.Person(maya.id))
        assertEquals(maya, model.state.value.author)
        model.onIntent(ReportIntent.Choose(ReportReason.Hate))
        model.onIntent(ReportIntent.Write("n".repeat(2000)))
        model.onIntent(ReportIntent.Block(true))
        model.onIntent(ReportIntent.Submit)
        assertTrue(model.state.value.isAsking)
        assertEquals(emptyList(), reports.sent)
        model.onIntent(ReportIntent.Confirm)
        assertEquals(listOf("user 1 hate ${"n".repeat(1000)}"), reports.sent)
        assertEquals(listOf("block 1"), follows.sent)
        assertEquals(ReportEffect.Sent(maya), model.effects.first())
    }

    @Test
    fun aRefusedReportBlocksNobodyAndCanBeSentAgain() = runTest {
        reports.answer = AppResult.failure(AppError.Network.ClientError(404))
        val model = model(ReportSubject.Message("m1"), maya)
        model.onIntent(ReportIntent.Choose(ReportReason.Other))
        model.onIntent(ReportIntent.Block(true))
        model.onIntent(ReportIntent.Submit)
        assertEquals(ReportEffect.Gone, model.effects.first())
        assertEquals(emptyList(), follows.sent)
        assertFalse(model.state.value.isSending)
        assertEquals(ReportReason.Other, model.state.value.reason)
    }

    @Test
    fun aGameGetsOneTextForItsModerators() = runTest {
        val model = model(ReportSubject.Room("r1", game = "g1"))
        model.onIntent(ReportIntent.Choose(ReportReason.Violence))
        model.onIntent(ReportIntent.Write("loud"))
        model.onIntent(ReportIntent.Submit)
        assertEquals(listOf("Room(game=g1, room=r1) Violence or threats: loud"), games)
        assertEquals(500, ReportViewModel.forModerators(ReportReason.Spam, "x".repeat(900)).length)
    }

    @Test
    fun theViewerAndGuestsCanNotBeBlocked() = runTest {
        assertNull(model(ReportSubject.Post("p"), Author("me", "me")).state.value.author)
        assertNull(model(ReportSubject.Message("m"), Author.Guest).state.value.author)
        follows.setBlocked(maya.id, true)
        assertNull(model(ReportSubject.Post("p"), maya).state.value.author)
    }
}
