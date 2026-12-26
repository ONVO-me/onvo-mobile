package me.onvo.feature.auth.links

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.mvi.MviViewModel

data class AuthorizeState(
    /** Null for a request that nobody should answer. */
    val appName: String? = null,
    val account: Author? = null,
    val isWorking: Boolean = false,
    val hasFailed: Boolean = false,
)

sealed interface AuthorizeIntent {
    data object Approve : AuthorizeIntent

    data object Refuse : AuthorizeIntent
}

sealed interface AuthorizeEffect {
    /** Back to the other app. The address was checked against the ones we know. */
    data class GoTo(val url: String) : AuthorizeEffect
}

/** "Sign in with ONVO" in another app of ours. */
class AuthorizeViewModel(
    url: String,
    private val auth: AuthRepository,
    session: SessionStore,
) : MviViewModel<AuthorizeState, AuthorizeIntent, AuthorizeEffect>(AuthorizeState()) {
    private val request = AuthorizeRequest.parse(url)

    init {
        update { copy(appName = request?.appName, account = session.me) }
    }

    override fun onIntent(intent: AuthorizeIntent) {
        val request = request ?: return
        if (state.value.isWorking || state.value.appName == null) return
        when (intent) {
            AuthorizeIntent.Refuse -> send(AuthorizeEffect.GoTo(request.refusal))
            AuthorizeIntent.Approve -> approve(request)
        }
    }

    private fun approve(request: AuthorizeRequest) {
        update { copy(isWorking = true, hasFailed = false) }
        viewModelScope.launch {
            val answer = try {
                auth.approve(request)
            } finally {
                update { copy(isWorking = false) }
            }
            when (answer) {
                is AppResult.Success -> send(AuthorizeEffect.GoTo(answer.value))
                // The server knows the app, but not this address.
                is AppResult.Failure ->
                    if (answer.error.status == 400) update { copy(appName = null) } else update { copy(hasFailed = true) }
            }
        }
    }
}
