package me.onvo.feature.auth.links

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.domain.session.member
import me.onvo.feature.auth.signin.Problem
import me.onvo.mvi.MviViewModel

enum class VerifyPhase { Working, Done, Refused, Missing, Offline, Unreachable }

data class VerifyEmailState(
    val phase: VerifyPhase = VerifyPhase.Working,
    /** Only a member has an address to send another mail to. */
    val canSendAgain: Boolean = false,
    val isSending: Boolean = false,
)

sealed interface VerifyEmailIntent {
    data object Retry : VerifyEmailIntent

    data object SendAgain : VerifyEmailIntent
}

sealed interface VerifyEmailEffect {
    data object Verified : VerifyEmailEffect

    data object Sent : VerifyEmailEffect

    data class NotSent(val problem: Problem) : VerifyEmailEffect
}

/** The link in the mail that confirms an address. It works for whoever opens it. */
class VerifyEmailViewModel(
    private val token: String,
    private val auth: AuthRepository,
    private val account: AccountRepository,
    private val session: SessionStore,
) : MviViewModel<VerifyEmailState, VerifyEmailIntent, VerifyEmailEffect>(VerifyEmailState()) {
    init {
        verify()
    }

    override fun onIntent(intent: VerifyEmailIntent) {
        when (intent) {
            VerifyEmailIntent.Retry -> verify()
            VerifyEmailIntent.SendAgain -> sendAgain()
        }
    }

    private fun verify() {
        if (token.length !in TOKEN_LENGTH) return failed(VerifyPhase.Missing)
        update { copy(phase = VerifyPhase.Working) }
        viewModelScope.launch {
            when (val answer = auth.verifyEmail(token)) {
                is AppResult.Success -> {
                    update { copy(phase = VerifyPhase.Done) }
                    send(VerifyEmailEffect.Verified)
                    if (session.isMember) {
                        session.refresh()
                        account.load(force = true)
                    }
                }
                is AppResult.Failure -> {
                    val error = answer.error
                    failed(
                        when {
                            error.status in REFUSALS -> VerifyPhase.Refused
                            error.isOffline -> VerifyPhase.Offline
                            else -> VerifyPhase.Unreachable
                        },
                    )
                }
            }
        }
    }

    private fun failed(phase: VerifyPhase) {
        val isWaiting = session.state.value.member?.permissions?.isEmailVerified == false
        update { copy(phase = phase, canSendAgain = isWaiting) }
    }

    private fun sendAgain() {
        if (state.value.isSending) return
        update { copy(isSending = true) }
        viewModelScope.launch {
            val answer = try {
                auth.resendVerificationEmail()
            } finally {
                update { copy(isSending = false) }
            }
            when (answer) {
                is AppResult.Success -> send(VerifyEmailEffect.Sent)
                is AppResult.Failure -> send(VerifyEmailEffect.NotSent(Problem.ofMail(answer.error)))
            }
        }
    }

    private companion object {
        val TOKEN_LENGTH = 16..128
        val REFUSALS = setOf(401, 404, 422)
    }
}
