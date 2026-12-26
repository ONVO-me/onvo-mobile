package me.onvo.feature.rooms.parts

import androidx.compose.runtime.Immutable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.PastedGame

/** A field for a link to a room or to a game that is not in the Store. */
@Immutable
data class LinkState(
    val text: String = "",
    val result: Result = Result.Empty,
) {
    sealed interface Result {
        data object Empty : Result

        data object Checking : Result

        data object Invalid : Result

        /** Nobody can share a room in a game for one. */
        data object Solo : Result

        /** The game could not be looked up, which says nothing about the link. */
        data object Failed : Result

        data class Found(
            val game: Game,
        ) : Result
    }
}

/** Reads a pasted link. A link to a room goes to [openRoom] and leaves the field empty. */
class LinkReader(
    private val scope: CoroutineScope,
    private val games: GamesRepository,
    private val openRoom: (game: String, room: String) -> Unit,
) {
    private val current = MutableStateFlow(LinkState())
    val state: StateFlow<LinkState> = current.asStateFlow()
    private var reading: Job? = null

    fun type(text: String) {
        current.update { it.copy(text = text.take(LONGEST)) }
        read(wait = true)
    }

    fun retry() = read(wait = false)

    private fun read(wait: Boolean) {
        reading?.cancel()
        val typed = current.value.text.trim()
        if (typed.isEmpty()) return show(LinkState.Result.Empty)
        reading =
            scope.launch {
                if (wait) delay(PAUSE)
                val pasted = PastedGame.parse(typed) ?: return@launch show(LinkState.Result.Invalid)
                val room = pasted.ref.room
                if (room != null) {
                    current.value = LinkState()
                    return@launch openRoom(pasted.ref.id, room)
                }
                show(LinkState.Result.Checking)
                show(
                    when (val answer = games.load(pasted.ref.id)) {
                        is AppResult.Success ->
                            if (answer.value.isMultiplayer) {
                                LinkState.Result.Found(
                                    answer.value,
                                )
                            } else {
                                LinkState.Result.Solo
                            }
                        is AppResult.Failure -> if (answer.error.isNotFound) LinkState.Result.Invalid else LinkState.Result.Failed
                    },
                )
            }
    }

    private fun show(result: LinkState.Result) = current.update { it.copy(result = result) }

    private companion object {
        const val LONGEST = 1024
        val PAUSE = 250.milliseconds
    }
}
