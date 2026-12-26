package me.onvo.feature.settings.common

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.mvi.MviViewModel

/** What happens once on a page of the settings. */
sealed interface SettingsEffect {
    /** A short message. [undo] adds the button that takes the change back. */
    data class Say(
        val words: Words,
        val tone: Tone = Tone.Success,
        val undo: (() -> Unit)? = null,
    ) : SettingsEffect

    /** Something was saved. It can be felt. */
    data object Saved : SettingsEffect

    /** The sheet with the editor has nothing left to do. */
    data object CloseEditor : SettingsEffect

    enum class Tone { Success, Info, Failure }
}

/** Changing a setting, from any page: a failed change says why. */
abstract class SettingsViewModel<State, Intent>(
    initial: State,
) : MviViewModel<State, Intent, SettingsEffect>(initial) {
    /** True when the server took the change. */
    protected suspend fun save(
        failure: String = "settings.save.error",
        change: suspend () -> EmptyResult<AppError>,
    ): Boolean = when (val result = change()) {
        is AppResult.Success -> true
        is AppResult.Failure -> {
            result.error.words(failure)?.let(::sayFailed)
            false
        }
    }

    protected fun say(
        words: Words,
        undo: (() -> Unit)? = null,
    ) = send(SettingsEffect.Say(words, undo = undo))

    protected fun sayFailed(words: Words) = send(SettingsEffect.Say(words, SettingsEffect.Tone.Failure))
}
