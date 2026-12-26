package me.onvo.shared.people.ask

import androidx.lifecycle.SavedStateHandle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.core.error.Refusal
import me.onvo.core.result.AppResult
import me.onvo.domain.media.UploadKind
import me.onvo.domain.posts.PostAttachment
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.testkit.fakes.FakeQuestions
import me.onvo.testkit.fakes.FakeUploads
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.samples.QuestionSamples

@OptIn(ExperimentalCoroutinesApi::class)
class AskViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val questions = FakeQuestions(CoroutineScope(dispatcher))
    private val uploads = FakeUploads()
    private val session = FakeSession(QuestionSamples.leo)
    private val saved = SavedStateHandle()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(session: FakeSession = this.session) = AskViewModel("11", questions, uploads, session, saved)

    private fun refusal(
        status: Int,
        message: String,
    ): AppError = AppError.Network.ClientError(status, refusal = Refusal(status, "refused", message))

    @Test
    fun theBoxAlwaysAsksWithoutAName() {
        val model = model()
        model.onIntent(AskIntent.SetNamed(true))
        model.onIntent(AskIntent.Edit("  Hi there "))
        model.onIntent(AskIntent.Send(fromEditor = false))
        val draft = questions.asked.single()
        assertEquals("11", draft.recipient)
        assertEquals("Hi there", draft.body)
        assertTrue(draft.isAnonymous)
        assertEquals(AskPhase.Sent(named = false), model.state.value.phase)
        assertEquals("", model.state.value.text)
    }

    @Test
    fun aNameIsAChoiceThatIsNeverRemembered() {
        val model = model()
        model.onIntent(AskIntent.SetNamed(true))
        model.onIntent(AskIntent.Edit("Hi"))
        model.onIntent(AskIntent.Send(fromEditor = true))
        assertFalse(questions.asked.single().isAnonymous)
        assertEquals(AskPhase.Sent(named = true), model.state.value.phase)
        assertFalse(model.state.value.isNamed)

        model.onIntent(AskIntent.SetNamed(true))
        model.onIntent(AskIntent.OpenEditor)
        assertFalse(model.state.value.isNamed)
    }

    @Test
    fun aGuestHasNoNameToAskWith() {
        val model = model(FakeSession())
        model.onIntent(AskIntent.SetNamed(true))
        model.onIntent(AskIntent.Edit("Hi"))
        model.onIntent(AskIntent.Send(fromEditor = true))
        assertTrue(questions.asked.single().isAnonymous)
    }

    @Test
    fun signingOutTakesTheNameAway() {
        val model = model()
        model.onIntent(AskIntent.SetNamed(true))
        session.lookAround()
        assertFalse(model.state.value.isNamed)
    }

    @Test
    fun emptyQuestionsAreNotSentAndLongOnesAreCut() {
        val model = model()
        model.onIntent(AskIntent.Edit(" \n "))
        model.onIntent(AskIntent.Send(fromEditor = false))
        assertTrue(questions.asked.isEmpty())
        model.onIntent(AskIntent.Edit("a".repeat(449)))
        assertNull(model.state.value.left)
        model.onIntent(AskIntent.Edit("a".repeat(600)))
        assertEquals(500, model.state.value.text.length)
        assertEquals(0, model.state.value.left)
    }

    /** Refused questions add up to a ban, so one tap is one request. */
    @Test
    fun aSecondTapDoesNotSendAgain() {
        val gate = CompletableDeferred<Unit>()
        questions.gate = gate
        val model = model()
        model.onIntent(AskIntent.Edit("Hi"))
        repeat(3) { model.onIntent(AskIntent.Send(fromEditor = false)) }
        model.onIntent(AskIntent.Edit("Something else"))
        gate.complete(Unit)
        assertEquals(1, questions.asked.size)
    }

    @Test
    fun aRefusalKeepsTheQuestionUntilItChanges() {
        questions.asks = AppResult.failure(refusal(422, "Message rejected by recipient filters"))
        val model = model()
        model.onIntent(AskIntent.Edit("Hi"))
        model.onIntent(AskIntent.Send(fromEditor = false))
        assertEquals(AskRefusal.Content, model.state.value.refusal)
        assertEquals("Hi", model.state.value.text)
        model.onIntent(AskIntent.Edit("Hello"))
        assertNull(model.state.value.refusal)
    }

    @Test
    fun aClosedInboxSaysWhoMayAsk() {
        val answers =
            mapOf(
                "This user is not accepting messages right now" to AskRefusal.Closed,
                "This user only accepts messages from people they follow" to AskRefusal.FollowedOnly,
                "This user only accepts messages from registered accounts" to AskRefusal.MembersOnly,
                "This user only accepts messages from verified accounts" to AskRefusal.VerifiedOnly,
                "This user is not accepting questions from your region" to AskRefusal.Region,
                "This user is not accepting that kind of attachment" to AskRefusal.Attachment,
                "Something new" to AskRefusal.Closed,
            )
        for ((message, why) in answers) assertEquals(why, AskRefusal.of(refusal(403, message)), message)
        assertEquals(AskRefusal.Unavailable, AskRefusal.of(refusal(404, "")))
        assertEquals(AskRefusal.Limited, AskRefusal.of(AppError.Network.RateLimited()))
        assertEquals(AskRefusal.Offline, AskRefusal.of(AppError.Network.NoConnection()))
    }

    @Test
    fun aPictureIsUploadedOnceForTwoTries() {
        questions.asks = AppResult.failure(AppError.Network.NoConnection())
        val model = model()
        model.onIntent(AskIntent.Attach(ComposerAttachment.Picture(byteArrayOf(1))))
        assertTrue(model.state.value.canSend, "A picture needs no words")
        repeat(2) { model.onIntent(AskIntent.Send(fromEditor = true)) }
        assertEquals(listOf(UploadKind.MessageMedia), uploads.kinds)
        assertEquals(2, questions.asked.size)
        assertNull(questions.asked.last().body)
        assertEquals("file-1", (questions.asked.last().attachment as PostAttachment.Photo).file.id)
    }

    @Test
    fun aFailedUploadSendsNothing() {
        uploads.failure = AppError.Network.PlanRequired(PlanReason.Storage)
        val model = model()
        model.onIntent(AskIntent.Edit("Hi"))
        model.onIntent(AskIntent.Attach(ComposerAttachment.Picture(byteArrayOf(1))))
        model.onIntent(AskIntent.Send(fromEditor = true))
        assertEquals(AskRefusal.Storage, model.state.value.refusal)
        assertTrue(questions.asked.isEmpty())
        assertEquals("Hi", model.state.value.text)
    }

    /** The system may end the app while somebody looks something up elsewhere. */
    @Test
    fun theTextSurvivesTheEndOfTheProcess() {
        model().onIntent(AskIntent.Edit("Half a thought"))
        assertEquals("Half a thought", model().state.value.text)
    }
}
