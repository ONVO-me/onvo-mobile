package me.onvo.feature.questions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import kotlin.test.Test
import me.onvo.core.error.AppError
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SentStatus
import me.onvo.feature.questions.answer.AnswerContent
import me.onvo.feature.questions.answer.AnswerState
import me.onvo.feature.questions.question.QuestionScreen
import me.onvo.feature.questions.question.QuestionState
import me.onvo.feature.questions.question.QuestionState.Phase
import me.onvo.feature.questions.question.SenderHints
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.tools.compose.AttachmentTool
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.samples.QuestionSamples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class QuestionShots {
    private val arabic = listOf(ShotSpec(language = "ar"), ShotSpec(language = "ar", isDark = false))
    private val one = listOf(ShotSpec(isDark = false))

    private fun shots(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(
        name,
        specs,
        theme = { spec, inner ->
            OnvoTheme(spec.isDark, spec.language) {
                CompositionLocalProvider(LocalNavigator provides FakeNavigator()) {
                    OnvoSheetHost { inner() }
                }
            }
        },
        content = content,
    )

    private fun page(
        name: String,
        question: Question,
        specs: List<ShotSpec> = standardShots,
        hasPlus: Boolean = false,
    ) = shots(name, specs) {
        QuestionScreen(QuestionState(Phase.Shown(question), hasPlus = hasPlus, me = QuestionSamples.maya), {}, {})
    }

    @Test
    fun received() {
        page("question", QuestionSamples.anonymous, standardShots + extremeShots)
        page("question-arabic", QuestionSamples.arabic, arabic)
        page("question-long", QuestionSamples.long, one)
        page("question-named", QuestionSamples.named)
        page("question-plus", QuestionSamples.revealed, one, hasPlus = true)
        page("question-song", QuestionSamples.song, one)
        page("question-picture", QuestionSamples.picture, one)
    }

    @Test
    fun covered() = page("question-covered", QuestionSamples.covered).let { }

    @Test
    fun sent() {
        page("sent-locked", QuestionSamples.waiting, standardShots + extremeShots)
        page("sent-seen", QuestionSamples.seen, one, hasPlus = true)
        page("sent-delivered", QuestionSamples.waiting.copy(sent = SentStatus(false, SentStatus.Delivery.Delivered)), one, hasPlus = true)
        page("sent-answered", QuestionSamples.answered)
    }

    @Test
    fun noQuestion() {
        shots("question-loading", one) { QuestionScreen(QuestionState(), {}, {}) }
        shots("question-gone") { QuestionScreen(QuestionState(Phase.Gone), {}, {}) }
        shots("question-failed", one) {
            QuestionScreen(QuestionState(Phase.Failed(AppError.Network.NoConnection())), {}, {})
        }
    }

    @Composable
    private fun OnSheet(content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) { content() }

    @Test
    fun hints() {
        shots("hints") { OnSheet { SenderHints(QuestionSamples.revealed, null, {}) } }
        shots("hints-locked") { OnSheet { SenderHints(QuestionSamples.anonymous, null, {}) } }
    }

    @Test
    fun answer() {
        val empty = AnswerState(QuestionSamples.anonymous, QuestionSamples.maya)
        val game = ComposerAttachment.Game(GameRef("mosslight", title = "Mosslight", creator = "leo"))
        answerShot("answer-empty", empty, standardShots + extremeShots)
        answerShot("answer-game", empty.copy(attachment = game))
        answerShot(
            "answer-over",
            empty.copy(question = QuestionSamples.named, text = "Rally games, always. ".repeat(50), phase = AnswerState.Phase.Editing),
            one,
        )
        answerShot("answer-busy", empty.copy(text = "Rally games, always.", attachment = game, phase = AnswerState.Phase.Posting), one)
    }

    private fun answerShot(
        name: String,
        state: AnswerState,
        specs: List<ShotSpec> = standardShots,
    ) = shots(name, specs) {
        Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) {
            AnswerContent(state, isCovered = false, {}, AttachmentTool.entries, {}, focuses = false)
        }
    }
}
