package me.onvo.feature.auth.signin

import androidx.lifecycle.SavedStateHandle
import kotlinx.collections.immutable.toPersistentList
import me.onvo.feature.auth.recovery.RecoveryState

/**
 * Keeps the place in the questions while the system closes the app in the background, for example
 * when somebody looks for the mail with the code. Passwords and codes are never part of it.
 */
internal class SavedAnswers(private val saved: SavedStateHandle) {
    fun keep(state: SignInState) {
        saved[PATH] = ArrayList(state.path.map { it.name })
        saved[IDENTIFIER] = state.identifier
        saved[USERNAME] = state.username
        saved[NAME] = state.name
        saved[SENT_TO] = state.recovery.sentTo
    }

    /** Null when there is nothing to go back to. */
    fun restore(fresh: SignInState): SignInState? {
        val names = saved.get<ArrayList<String>>(PATH).orEmpty()
        val path = names.mapNotNull { name -> SignInStep.entries.firstOrNull { it.name == name } }
        val sentTo = saved.get<String>(SENT_TO)
        val possible = path.takeWhile {
            when (it) {
                // The login of the provider is gone.
                SignInStep.Handle -> false
                SignInStep.Code -> fresh.registration != null
                SignInStep.RecoverCode -> sentTo != null
                else -> true
            }
        }
        if (possible.isEmpty()) return null
        return fresh.copy(
            path = possible.toPersistentList(),
            identifier = saved[IDENTIFIER] ?: "",
            username = saved[USERNAME] ?: "",
            name = saved[NAME] ?: "",
            recovery = RecoveryState(sentTo = sentTo),
        )
    }

    private companion object {
        const val PATH = "path"
        const val IDENTIFIER = "identifier"
        const val USERNAME = "username"
        const val NAME = "name"
        const val SENT_TO = "sentTo"
    }
}
