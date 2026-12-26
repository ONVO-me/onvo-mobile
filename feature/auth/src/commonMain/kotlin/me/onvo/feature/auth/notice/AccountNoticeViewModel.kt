package me.onvo.feature.auth.notice

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.auth.signin.KnownFace
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.SignInMemory
import me.onvo.mvi.MviViewModel

data class AccountNoticeState(
    val ending: LoginEnding? = null,
    /** Whose login ended. */
    val face: KnownFace? = null,
    /** The address waits to be confirmed, and "Later" was not said this week. */
    val asksForEmail: Boolean = false,
    val isSending: Boolean = false,
)

sealed interface AccountNoticeIntent {
    /** The person has read it, or signs in now. */
    data object CloseEnding : AccountNoticeIntent

    data object SendMail : AccountNoticeIntent

    data object Later : AccountNoticeIntent
}

sealed interface AccountNoticeEffect {
    data object MailSent : AccountNoticeEffect

    data class MailNotSent(val problem: Problem) : AccountNoticeEffect
}

/**
 * What the app has to say about the account above the tabs. It lives as long as the shell, so it
 * also sees who was signed in when the server ends the login.
 */
class AccountNoticeViewModel(
    private val auth: AuthRepository,
    private val account: AccountRepository,
    private val session: SessionStore,
    private val memory: SignInMemory,
    private val reminder: EmailReminder,
    private val clock: Clock = Clock.System,
) : MviViewModel<AccountNoticeState, AccountNoticeIntent, AccountNoticeEffect>(AccountNoticeState()) {
    private var lastMember: Author? = null

    init {
        viewModelScope.launch {
            combine(session.state, session.ended, ::Pair).collect { (state, ending) -> loginIs(state, ending) }
        }
        viewModelScope.launch {
            session.state
                .map { state -> state.member?.takeIf { !it.permissions.isEmailVerified }?.id }
                .distinctUntilChanged()
                .collectLatest(::watchEmail)
        }
    }

    private fun loginIs(state: SessionState, ending: LoginEnding?) {
        val member = state.member
        when {
            member != null -> lastMember = member.author
            ending == LoginEnding.Expired -> lastMember?.let(memory::remember)
            // A chosen sign-out leaves nothing behind.
            state == SessionState.SignedOut -> {
                lastMember = null
                memory.forgetFace()
            }
        }
        update { copy(ending = ending, face = if (ending == null) null else memory.face) }
    }

    /** Only the settings know whether there is an address at all. */
    private suspend fun watchEmail(waiting: String?) {
        update { copy(asksForEmail = false) }
        if (waiting == null || !reminder.isDue(waiting, clock.now())) return
        if (account.account.value.value?.id != waiting) account.load()
        account.account.map { it.value }.filterNotNull().collect { details ->
            val asks = details.id == waiting && !details.email.isNullOrBlank() && !details.emailVerified
            update { copy(asksForEmail = asks && reminder.isDue(waiting, clock.now())) }
        }
    }

    override fun onIntent(intent: AccountNoticeIntent) {
        when (intent) {
            AccountNoticeIntent.CloseEnding -> session.acknowledgeEnding()
            AccountNoticeIntent.Later -> postpone()
            AccountNoticeIntent.SendMail -> sendMail()
        }
    }

    private fun postpone() {
        session.state.value.member?.let { reminder.postpone(it.id, clock.now()) }
        update { copy(asksForEmail = false) }
    }

    private fun sendMail() {
        if (state.value.isSending) return
        update { copy(isSending = true) }
        viewModelScope.launch {
            val answer = try {
                auth.resendVerificationEmail()
            } finally {
                update { copy(isSending = false) }
            }
            when (answer) {
                is AppResult.Success -> {
                    send(AccountNoticeEffect.MailSent)
                    // The mail is on its way. Asking again would only be in the way.
                    postpone()
                }
                is AppResult.Failure -> send(AccountNoticeEffect.MailNotSent(Problem.ofMail(answer.error)))
            }
        }
    }
}
