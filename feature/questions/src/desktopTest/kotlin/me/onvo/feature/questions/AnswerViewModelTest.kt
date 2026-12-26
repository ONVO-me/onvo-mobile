package me.onvo.feature.questions

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.domain.games.GameRef
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.feature.questions.answer.AnswerEffect
import me.onvo.feature.questions.answer.AnswerIntent
import me.onvo.feature.questions.answer.AnswerState
import me.onvo.feature.questions.answer.AnswerViewModel
import me.onvo.feature.questions.answer.UnsentAttachments
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.testkit.fakes.FakeQuestions
import me.onvo.testkit.fakes.FakeUploads
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.samples.QuestionSamples

@OptIn(ExperimentalCoroutinesApi::class)
class AnswerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val questions = FakeQuestions(CoroutineScope(dispatcher)).apply { received.insert(QuestionSamples.anonymous) }
    private val uploads = FakeUploads()
    private val unsent = UnsentAttachments()
    private val game = ComposerAttachment.Game(GameRef("mosslight"))
    private val film = ComposerAttachment.Catalog(CatalogPick("5", "Paper Moon", "1973", null, CatalogKind.Movie))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(account: String = "11") =
        AnswerViewModel("7", questions, uploads, FakeSession(QuestionSamples.maya.copy(id = account)), unsent) { null }

    private fun AnswerViewModel.write(text: String) = onIntent(AnswerIntent.Edit(text))

    /** A link or a push can take the sheet away without asking. */
    @Test
    fun whatWasAttachedComesBackToItsQuestion() {
        model().onIntent(AnswerIntent.Attach(game))
        val again = model()
        assertEquals<Any?>(game, again.state.value.attachment)
        again.onIntent(AnswerIntent.RemoveAttachment)
        assertNull(model().state.value.attachment)
    }

    @Test
    fun nobodyElseSeesWhatWasAttached() {
        model("1").onIntent(AnswerIntent.Attach(game))
        assertNull(model("2").state.value.attachment)
        assertNull(model("1").state.value.attachment, "Another account was here")
        model("1").onIntent(AnswerIntent.Attach(game))
        unsent.clearSession()
        assertNull(model("1").state.value.attachment)
    }

    @Test
    fun anUnfinishedAnswerComesBack() = runTest(dispatcher) {
        model().apply {
            runCurrent()
            write("Something short")
        }
        advanceTimeBy(500)
        val again = model()
        runCurrent()
        assertEquals("Something short", again.state.value.text)
    }

    /** Closing at once must not write an empty text over the one that was not read yet. */
    @Test
    fun aDraftThatWasNotReadYetIsNotOverwritten() = runTest(dispatcher) {
        questions.drafts.texts["7"] = "Kept"
        model().onIntent(AnswerIntent.Save)
        runCurrent()
        assertEquals("Kept", questions.drafts.texts["7"])
    }

    @Test
    fun anAnswerNeedsWordsThatFit() = runTest(dispatcher) {
        val model = model()
        runCurrent()
        model.onIntent(AnswerIntent.Attach(game))
        assertFalse(model.state.value.canPublish, "A game alone is no answer")
        model.write("  \n")
        assertFalse(model.state.value.canPublish)
        model.write("a".repeat(1000))
        assertTrue(model.state.value.canPublish)
        model.write("a".repeat(1001))
        assertFalse(model.state.value.canPublish)
    }

    @Test
    fun publishingSendsTheTrimmedTextOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        questions.gate = gate
        val model = model()
        runCurrent()
        model.write(" Rally games. ")
        model.onIntent(AnswerIntent.Publish)
        model.onIntent(AnswerIntent.Publish)
        runCurrent()
        assertTrue(model.state.value.isBusy)
        model.write("Too late")
        gate.complete(Unit)
        assertEquals(AnswerEffect.Published("900"), model.effects.first())
        assertEquals(listOf("Rally games."), questions.published.map { it.second })
    }

    @Test
    fun aFailureKeepsEverything() = runTest(dispatcher) {
        questions.answers = listOf(AnswerOutcome.Failed(AppError.Network.NoConnection()))
        val model = model()
        runCurrent()
        model.write("Hello")
        model.onIntent(AnswerIntent.Attach(film))
        model.onIntent(AnswerIntent.Publish)
        assertIs<AnswerEffect.Failed>(model.effects.first())
        assertEquals("Hello", model.state.value.text)
        assertEquals<Any?>(film, model.state.value.attachment)
        assertEquals(AnswerState.Phase.Editing, model.state.value.phase)
        assertEquals("Hello", questions.drafts.texts["7"])
    }

    @Test
    fun anAttachmentThatIsGoneIsTakenOff() = runTest(dispatcher) {
        questions.answers = listOf(AnswerOutcome.AttachmentGone)
        val model = model()
        runCurrent()
        model.write("Hello")
        model.onIntent(AnswerIntent.Attach(game))
        model.onIntent(AnswerIntent.Publish)
        assertEquals(AnswerEffect.AttachmentGone, model.effects.first())
        assertNull(model.state.value.attachment)
        assertEquals("Hello", model.state.value.text)
    }

    /** The server does not keep an upload forever. */
    @Test
    fun aLostUploadIsSentOnceMore() = runTest(dispatcher) {
        questions.answers = listOf(AnswerOutcome.AttachmentGone, AnswerOutcome.Published("901"))
        val model = model()
        runCurrent()
        model.write("Look")
        model.onIntent(AnswerIntent.Attach(ComposerAttachment.Picture(byteArrayOf(1))))
        model.onIntent(AnswerIntent.Publish)
        assertEquals(AnswerEffect.Published("901"), model.effects.first())
        assertEquals(listOf("file-1", "file-2"), questions.published.map { (it.third as PostAttachment.Photo).file.id })
    }

    @Test
    fun aSecondTryUsesTheFinishedUpload() = runTest(dispatcher) {
        questions.answers = listOf(AnswerOutcome.Failed(AppError.Network.Timeout()), AnswerOutcome.Published("901"))
        val model = model()
        runCurrent()
        model.write("Look")
        model.onIntent(AnswerIntent.Attach(ComposerAttachment.Picture(byteArrayOf(1))))
        repeat(2) {
            model.onIntent(AnswerIntent.Publish)
            model.effects.first()
        }
        assertEquals(1, uploads.kinds.size)
    }

    @Test
    fun aFullAccountIsToldAboutThePlans() = runTest(dispatcher) {
        uploads.failure = AppError.Network.PlanRequired(PlanReason.Storage)
        val model = model()
        runCurrent()
        model.write("Look")
        model.onIntent(AnswerIntent.Attach(ComposerAttachment.Picture(byteArrayOf(1))))
        model.onIntent(AnswerIntent.Publish)
        assertIs<AnswerEffect.Full>(model.effects.first())
        assertTrue(questions.published.isEmpty())
    }

    @Test
    fun aPastedGameBecomesACardOnlyBehindWords() = runTest(dispatcher) {
        val model = model()
        runCurrent()
        model.write("https://onvo.me/games/mosslight")
        assertNull(model.state.value.attachment)
        model.write("")
        model.write("Try this https://onvo.me/games/mosslight")
        assertEquals("Try this", model.state.value.text)
        assertEquals("mosslight", (model.state.value.attachment as ComposerAttachment.Game).ref.id)
    }

    @Test
    fun aPastedGameDoesNotReplaceAPicture() = runTest(dispatcher) {
        val model = model()
        runCurrent()
        model.onIntent(AnswerIntent.Attach(film))
        model.write("Try this https://onvo.me/games/mosslight")
        assertEquals<Any?>(film, model.state.value.attachment)
        assertEquals("Try this https://onvo.me/games/mosslight", model.state.value.text)
    }
}
