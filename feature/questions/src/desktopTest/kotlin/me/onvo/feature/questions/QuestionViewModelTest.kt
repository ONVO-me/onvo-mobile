package me.onvo.feature.questions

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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.questions.SenderLocation
import me.onvo.feature.questions.question.QuestionIntent
import me.onvo.feature.questions.question.QuestionState.Phase
import me.onvo.feature.questions.question.QuestionViewModel
import me.onvo.testkit.fakes.FakeQuestions
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.samples.QuestionSamples

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val questions = FakeQuestions(CoroutineScope(dispatcher))
    private val session = FakeSession(QuestionSamples.maya)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(id: String = "7") = QuestionViewModel(id, questions, session)

    @Test
    fun aQuestionFromAListIsThereAtOnce() {
        questions.received.insert(QuestionSamples.anonymous)
        assertEquals(QuestionSamples.anonymous, model().state.value.question)
        assertEquals(0, questions.loadCount)
    }

    @Test
    fun aQuestionFromAPushIsLoaded() {
        questions.loads = AppResult.success(QuestionSamples.anonymous)
        assertEquals(
            "7",
            model()
                .state.value.question
                ?.id,
        )
    }

    @Test
    fun aMissingQuestionIsGoneAndAFailureCanBeRetried() {
        assertEquals(Phase.Gone, model().state.value.phase)

        questions.loads = AppResult.failure(AppError.Network.NoConnection())
        val model = model()
        assertIs<Phase.Failed>(model.state.value.phase)
        questions.loads = AppResult.success(QuestionSamples.anonymous)
        model.onIntent(QuestionIntent.Retry)
        assertIs<Phase.Shown>(model.state.value.phase)
    }

    /** The server finds received questions by ID only. */
    @Test
    fun aSentQuestionIsLookedUpInItsList() {
        questions.onServerSent = listOf(QuestionSamples.waiting)
        assertEquals(QuestionSamples.waiting, model("20").state.value.question)
    }

    @Test
    fun thePageKeepsAQuestionThatLeftTheLists() {
        questions.received.insert(QuestionSamples.anonymous)
        val model = model()
        questions.received.remove("7")
        assertEquals(
            "7",
            model.state.value.question
                ?.id,
        )
    }

    @Test
    fun aCoveredQuestionOpensOnlyForThisVisit() {
        questions.received.insert(QuestionSamples.covered)
        val model = model("15")
        assertTrue(model.state.value.isCovered)
        model.onIntent(QuestionIntent.Reveal(true))
        assertFalse(model.state.value.isCovered)
        assertTrue(model("15").state.value.isCovered)
    }

    @Test
    fun onlyAnUnseenReceivedQuestionIsMarkedAsSeen() {
        questions.received.insert(QuestionSamples.anonymous)
        questions.received.insert(QuestionSamples.named.copy(isSeen = true))
        questions.sent.insert(QuestionSamples.waiting)
        listOf("7", "9", "20").forEach { model(it).onIntent(QuestionIntent.Looked) }
        assertEquals(listOf("7"), questions.seen)
    }

    @Test
    fun aNewPlanAsksForTheHintsAgain() {
        questions.received.insert(QuestionSamples.anonymous)
        val model = model()
        questions.loads = AppResult.success(QuestionSamples.revealed.copy(id = "7"))
        session.signIn(QuestionSamples.maya, isPlus = true)
        assertTrue(model.state.value.hasPlus)
        assertEquals(
            QuestionSamples.revealed.hint,
            model.state.value.question
                ?.hint,
        )
    }

    @Test
    fun aFailedReloadLeavesTheQuestion() {
        questions.received.insert(QuestionSamples.anonymous)
        val model = model()
        questions.loads = AppResult.failure(AppError.Network.Timeout())
        session.signIn(QuestionSamples.maya, isPlus = true)
        assertIs<Phase.Shown>(model.state.value.phase)
    }

    @Test
    fun thePlaceIsOnlyAskedForWithHints() {
        val place = SenderLocation("JO", null, 31.0, 36.0, isPrecise = false)
        questions.location = AppResult.success(place)
        questions.received.insert(QuestionSamples.anonymous)
        questions.received.insert(QuestionSamples.revealed)
        val locked = model("7").apply { onIntent(QuestionIntent.OpenHints) }
        val revealed = model("8").apply { onIntent(QuestionIntent.OpenHints) }
        assertNull(locked.state.value.place)
        assertEquals(place, revealed.state.value.place)
    }
}
