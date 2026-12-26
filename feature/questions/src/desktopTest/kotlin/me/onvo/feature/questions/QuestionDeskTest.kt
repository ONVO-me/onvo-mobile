package me.onvo.feature.questions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.testkit.fakes.FakeQuestions

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionDeskTest {
    private val scope = CoroutineScope(UnconfinedTestDispatcher())
    private val questions = FakeQuestions(scope)
    private val desk = QuestionDesk(questions, scope)
    private val told = mutableListOf<QuestionOutcome>()

    @Test
    fun archivingOffersToTakeItBackAndTheWayBackIsSilent() {
        desk.setArchived("7", true, told::add)
        assertEquals<List<QuestionOutcome>>(listOf(QuestionOutcome.Archived("7")), told)
        desk.setArchived("7", false, told::add)
        assertEquals(1, told.size)
        assertEquals(listOf("archive 7 true", "archive 7 false"), questions.calls)
    }

    @Test
    fun blockingAndTakingBackAreConfirmedAndDeletingIsSilent() {
        desk.setSenderBlocked("7", true, told::add)
        desk.setSenderBlocked("7", false, told::add)
        desk.unsend("20", told::add)
        desk.delete("7", told::add)
        assertEquals(listOf(QuestionOutcome.SenderBlocked, QuestionOutcome.SenderUnblocked, QuestionOutcome.Unsent), told)
    }

    @Test
    fun aFailureIsTold() {
        questions.changes = AppResult.failure(AppError.Network.NoConnection())
        desk.delete("7", told::add)
        questions.changes = AppResult.failure(AppError.Network.ClientError(409))
        desk.unsend("20", told::add)
        val (offline, late) = told.map { it as QuestionOutcome.Refused }
        assertTrue(offline.isOffline)
        assertFalse(offline.isAnswered)
        assertTrue(late.isAnswered)
    }

    /** The page is closed long before the server answers. */
    @Test
    fun aChangeGoesOnWithoutThePage() {
        questions.gate = CompletableDeferred()
        desk.setArchived("7", true, told::add)
        assertTrue(told.isEmpty())
        questions.gate?.complete(Unit)
        assertEquals(1, told.size)
    }
}
