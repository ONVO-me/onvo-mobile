package me.onvo.feature.questions

import androidx.navigation3.runtime.EntryProviderScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.core.result.getOrNull
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.feature.questions.answer.AnswerViewModel
import me.onvo.feature.questions.answer.UnsentAttachments
import me.onvo.feature.questions.question.QuestionRoot
import me.onvo.feature.questions.question.QuestionViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.shared.people.ask.AskViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module

/** Anonymous messages: asking, reading and answering them. The box on profiles lives in `:shared:people`. */
object QuestionsFeature : Feature {
    override val modules =
        listOf(
            module {
                // On the main thread, because every change ends with a message on the screen.
                single { QuestionDesk(get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), get(), get()) }
                single { UnsentAttachments() } bind SessionScopedCache::class
                viewModel { parameters -> QuestionViewModel(parameters.get(), get(), get()) }
                viewModel { parameters ->
                    val games = get<GamesRepository>()
                    AnswerViewModel(parameters.get(), get(), get(), get(), get()) { games.load(it).getOrNull() }
                }
                viewModel { parameters -> AskViewModel(parameters.get(), get(), get(), get(), get()) }
            },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Question> { QuestionRoot(it.messageId) }
    }
}
