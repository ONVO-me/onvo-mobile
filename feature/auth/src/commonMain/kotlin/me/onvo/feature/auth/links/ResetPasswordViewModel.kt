package me.onvo.feature.auth.links

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.feature.auth.recovery.PasswordRecovery
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.recovery.RecoveryState
import me.onvo.feature.auth.signin.Secret
import me.onvo.feature.auth.signin.SignInMemory
import me.onvo.feature.auth.system.SavedPasswords
import me.onvo.mvi.MviViewModel

/** The pages behind the link in a mail about a forgotten password. */
enum class ResetPage { Link, Dead, Recover, RecoverCode, Done }

data class ResetPasswordState(
    val link: RecoveryState = RecoveryState(),
    /** For a link that does not work any more. */
    val code: RecoveryState = RecoveryState(),
    val asked: ResetPage = ResetPage.Link,
    val isLeaving: Boolean = false,
) {
    val page: ResetPage
        get() = when {
            link.isDone || code.isDone -> ResetPage.Done
            asked == ResetPage.Link && link.isLinkDead -> ResetPage.Dead
            else -> asked
        }

    val isPrecious: Boolean
        get() = isLeaving || page == ResetPage.RecoverCode || (page == ResetPage.Link && link.password.text.isNotEmpty())
}

sealed interface ResetPasswordIntent {
    data class Type(val field: RecoveryField, val text: String) : ResetPasswordIntent {
        override fun toString() = "Type($field)"
    }

    data object Next : ResetPasswordIntent

    data object Back : ResetPasswordIntent

    data object AskForCode : ResetPasswordIntent

    data object SendAgain : ResetPasswordIntent
}

sealed interface ResetPasswordEffect {
    data object Close : ResetPasswordEffect

    data object Refused : ResetPasswordEffect

    data object Updated : ResetPasswordEffect

    data object MailSent : ResetPasswordEffect

    /** The new password counts, and nobody is signed in with it yet. */
    data object SignIn : ResetPasswordEffect
}

/**
 * A new password with the link of a mail, which belongs to one account, whoever is signed in. The
 * settings come without a link and start with asking for a code.
 *
 * @param identifier what to fill in for the code. The settings know the address.
 */
class ResetPasswordViewModel(
    private val token: String?,
    identifier: String,
    private val auth: AuthRepository,
    private val session: SessionStore,
    private val memory: SignInMemory,
    private val passwords: SavedPasswords,
) : MviViewModel<ResetPasswordState, ResetPasswordIntent, ResetPasswordEffect>(
        ResetPasswordState(asked = if (token == null) ResetPage.Recover else ResetPage.Link),
    ) {
    private val link = PasswordRecovery(auth, token)
    private val code = PasswordRecovery(auth)
    private val current get() = if (state.value.page == ResetPage.Link) link else code

    init {
        code.start(identifier)
        update { copy(link = this@ResetPasswordViewModel.link.state.value) }
        viewModelScope.launch {
            combine(link.state, code.state, ::Pair).collect { (link, code) -> update { copy(link = link, code = code) } }
        }
    }

    override fun onIntent(intent: ResetPasswordIntent) {
        when (intent) {
            is ResetPasswordIntent.Type -> current.type(intent.field, intent.text)
            ResetPasswordIntent.Next -> next()
            ResetPasswordIntent.Back ->
                when (state.value.page) {
                    ResetPage.RecoverCode -> update { copy(asked = ResetPage.Recover) }
                    ResetPage.Recover -> if (token == null) send(ResetPasswordEffect.Close) else update { copy(asked = ResetPage.Link) }
                    else -> send(ResetPasswordEffect.Close)
                }
            ResetPasswordIntent.AskForCode -> update { copy(asked = ResetPage.Recover) }
            ResetPasswordIntent.SendAgain -> viewModelScope.launch {
                send(if (code.send()) ResetPasswordEffect.MailSent else ResetPasswordEffect.Refused)
            }
        }
    }

    private fun next() {
        if (state.value.isLeaving) return
        viewModelScope.launch {
            when (state.value.page) {
                ResetPage.Link -> if (link.submit()) send(ResetPasswordEffect.Updated) else send(ResetPasswordEffect.Refused)
                ResetPage.Dead -> update { copy(asked = ResetPage.Recover) }
                ResetPage.Recover -> {
                    val isSent = code.send()
                    if (isSent && state.value.page == ResetPage.Recover) update { copy(asked = ResetPage.RecoverCode) }
                    if (!isSent) send(ResetPasswordEffect.Refused)
                }
                ResetPage.RecoverCode -> replaceWithCode()
                ResetPage.Done -> leave()
            }
        }
    }

    /** With a code it is known whose password it is, so signing in needs no second page. */
    private suspend fun replaceWithCode() {
        val password = Secret(code.state.value.password.text)
        if (!code.submit()) return send(ResetPasswordEffect.Refused)
        send(ResetPasswordEffect.Updated)
        val account = code.state.value.sentTo ?: return
        update { copy(isLeaving = true) }
        val answer = try {
            auth.signIn(account, password.text)
        } finally {
            update { copy(isLeaving = false) }
        }
        if (answer is AppResult.Success) {
            memory.lastWay = SignInMemory.EMAIL
            memory.forgetFace()
            passwords.offer(account, password.text)
            send(ResetPasswordEffect.Close)
        }
    }

    /**
     * The new password ended all sessions of its account. Asking the server shows whether the one
     * on this device was among them.
     */
    private suspend fun leave() {
        update { copy(isLeaving = true) }
        if (session.isMember) session.refresh()
        update { copy(isLeaving = false) }
        send(if (session.isMember) ResetPasswordEffect.Close else ResetPasswordEffect.SignIn)
    }
}
