package me.onvo.feature.studio.fresh

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.format.clippedTo
import me.onvo.core.format.trimmedTo
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.mvi.MviViewModel

@Immutable
data class NewGameState(
    val title: String = "",
    val isNaming: Boolean = false,
    val isCreating: Boolean = false,
    /** The key of a text. */
    val problem: String? = null,
)

sealed interface NewGameIntent {
    data object StartNaming : NewGameIntent

    data class Rename(
        val title: String,
    ) : NewGameIntent

    data object Create : NewGameIntent
}

sealed interface NewGameEffect {
    data class Open(
        val game: String,
    ) : NewGameEffect

    data object Failed : NewGameEffect
}

/** An empty draft with a name. */
class NewGameViewModel(
    private val builds: BuildRepository,
) : MviViewModel<NewGameState, NewGameIntent, NewGameEffect>(NewGameState()) {
    /** Made once, so that a second try can not make a second game. */
    private var id: String? = null

    override fun onIntent(intent: NewGameIntent) {
        when (intent) {
            NewGameIntent.StartNaming -> update { copy(isNaming = true) }
            is NewGameIntent.Rename -> update { copy(title = intent.title.clippedTo(GameLimits.title), problem = null) }
            NewGameIntent.Create -> create()
        }
    }

    private fun create() {
        if (state.value.isCreating) return
        update { copy(isCreating = true, problem = null) }
        val title =
            state.value.title
                .trimmedTo(GameLimits.title)
                .ifEmpty { Strings.text("studio.new.untitled") }
        val game = id ?: GameID.new(title).also { id = it }
        val listing = GameManifest(title = title, category = GameCategory.Adventure, defaultLocale = Strings.language.value)
        viewModelScope.launch {
            val answer = builds.create(NewGame(listing, game))
            update { copy(isCreating = false) }
            when (answer) {
                is AppResult.Success -> send(NewGameEffect.Open(answer.value.id))
                is AppResult.Failure -> {
                    update { copy(problem = ProjectFailure.of(answer.error).textKey) }
                    send(NewGameEffect.Failed)
                }
            }
        }
    }
}
