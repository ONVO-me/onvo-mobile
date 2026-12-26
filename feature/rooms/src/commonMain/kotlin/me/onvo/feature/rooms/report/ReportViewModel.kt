package me.onvo.feature.rooms.report

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.format.clippedTo
import me.onvo.core.format.fits
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.games.GamesRepository
import me.onvo.feature.rooms.report.ReportContract.Effect
import me.onvo.feature.rooms.report.ReportContract.Intent
import me.onvo.feature.rooms.report.ReportContract.State
import me.onvo.mvi.MviViewModel

/** Tells ONVO about a public room. */
object ReportContract {
    @Immutable
    data class State(
        val text: String = "",
        val isSending: Boolean = false,
        val hasFailed: Boolean = false,
    ) {
        val canSend: Boolean get() = !isSending && text.fits(GameLimits.reportReason)
    }

    sealed interface Intent {
        data class Write(
            val text: String,
        ) : Intent

        data object Send : Intent
    }

    sealed interface Effect {
        data object Sent : Effect
    }
}

class ReportViewModel(
    private val game: String,
    private val room: String,
    private val games: GamesRepository,
) : MviViewModel<State, Intent, Effect>(State()) {
    override fun onIntent(intent: Intent) {
        when (intent) {
            is Intent.Write -> update { copy(text = intent.text.clippedTo(GameLimits.reportReason), hasFailed = false) }
            Intent.Send -> submit()
        }
    }

    private fun submit() {
        if (!state.value.canSend) return
        val reason = state.value.text.trim()
        update { copy(isSending = true, hasFailed = false) }
        viewModelScope.launch {
            var answer = games.report(GameReportTarget.Room(game, room), reason)
            // The room closed in the meantime. Its game can still answer for it.
            if (answer is AppResult.Failure && answer.error.isNotFound) answer = games.report(GameReportTarget.Page(game), reason)
            update { copy(isSending = false, hasFailed = answer is AppResult.Failure) }
            if (answer is AppResult.Success) this@ReportViewModel.send(Effect.Sent)
        }
    }
}
