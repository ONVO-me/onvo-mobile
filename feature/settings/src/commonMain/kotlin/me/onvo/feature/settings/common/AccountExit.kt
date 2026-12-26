package me.onvo.feature.settings.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.play.PlayCenter

/**
 * Leaving: signing out here or everywhere, and closing the account.
 *
 * It outlives the page that asked for it, because the page goes away with the login. That is why
 * the outcome goes to a function and not through the view model of a page.
 */
class AccountExit(
    private val auth: AuthRepository,
    private val accounts: AccountRepository,
    private val play: PlayCenter,
    private val owner: OwnerCheck,
    private val scope: CoroutineScope,
) {
    enum class Step { SigningOut, Deactivating, Deleting }

    private val current = MutableStateFlow<Step?>(null)

    /** What is going on. Null most of the time. */
    val running: StateFlow<Step?> = current.asStateFlow()

    val isInRoom: Boolean get() = play.nowPlaying.value?.roomId != null

    /** Always ends the login on this device. [say] hears it when the server could not be told. */
    fun signOut(
        everywhere: Boolean = false,
        say: (SettingsEffect.Say) -> Unit,
    ) = run(Step.SigningOut) {
        play.close()
        val wasHeard = (auth.signOut(everywhere) as? AppResult.Success)?.value == true
        if (!wasHeard) {
            say(SettingsEffect.Say(Words(if (everywhere) "auth.unheard.everywhere" else "auth.unheard.device"), SettingsEffect.Tone.Info))
        }
    }

    /** The server ends all sessions with it. Afterwards the app goes on as a guest. */
    fun close(
        how: AccountClosing,
        say: (SettingsEffect.Say) -> Unit,
    ) = run(if (how == AccountClosing.Delete) Step.Deleting else Step.Deactivating) {
        if (!owner.confirm()) return@run
        when (val result = accounts.close(how)) {
            is AppResult.Success -> {
                play.close()
                say(SettingsEffect.Say(Words(if (how == AccountClosing.Delete) "settings.close.deleted" else "settings.close.deactivated")))
            }
            is AppResult.Failure ->
                result.error.words("settings.account.actionError")?.let { say(SettingsEffect.Say(it, SettingsEffect.Tone.Failure)) }
        }
    }

    private fun run(
        step: Step,
        work: suspend () -> Unit,
    ) {
        if (!current.compareAndSet(null, step)) return
        scope.launch {
            try {
                work()
            } finally {
                current.value = null
            }
        }
    }
}
