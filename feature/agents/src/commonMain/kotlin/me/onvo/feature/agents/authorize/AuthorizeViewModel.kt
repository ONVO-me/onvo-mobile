package me.onvo.feature.agents.authorize

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.feature.agents.state.OwnerCheck
import me.onvo.mvi.MviViewModel

@Immutable
data class AuthorizeState(
    /** The app that asks. Null for a link that is not a request of an app we know. */
    val app: String? = null,
    /** The site that gets the answer. Null when it is an app on this device. */
    val destination: String? = null,
    val me: Author? = null,
    val isAllowing: Boolean = false,
    val hasFailed: Boolean = false,
)

sealed interface AuthorizeIntent {
    data object Allow : AuthorizeIntent

    data object Refuse : AuthorizeIntent
}

sealed interface AuthorizeEffect {
    /** The address belongs to an app we know, see [AuthorizeRequest]. */
    data class Return(
        val url: String,
    ) : AuthorizeEffect
}

/** Another ONVO app, such as the one on a TV, wants to use this account. */
class AuthorizeViewModel(
    url: String,
    private val auth: AuthRepository,
    session: SessionStore,
    private val owner: OwnerCheck,
) : MviViewModel<AuthorizeState, AuthorizeIntent, AuthorizeEffect>(initial(url, session)) {
    private val request = AuthorizeRequest.parse(url)

    override fun onIntent(intent: AuthorizeIntent) {
        val request = request?.takeIf { state.value.app != null } ?: return
        if (state.value.isAllowing) return
        when (intent) {
            AuthorizeIntent.Refuse -> send(AuthorizeEffect.Return(request.refusal))
            AuthorizeIntent.Allow -> {
                update { copy(isAllowing = true, hasFailed = false) }
                viewModelScope.launch {
                    // The other app gets a full login, so the owner of the phone says yes.
                    if (!owner.confirm()) return@launch update { copy(isAllowing = false) }
                    when (val answer = auth.approve(request)) {
                        is AppResult.Success -> {
                            update { copy(isAllowing = false) }
                            send(AuthorizeEffect.Return(answer.value))
                        }
                        // The server knows the app, but not this address. Then it must not be opened either.
                        is AppResult.Failure ->
                            if (answer.error.status == 400) {
                                update { AuthorizeState() }
                            } else {
                                update { copy(isAllowing = false, hasFailed = true) }
                            }
                    }
                }
            }
        }
    }

    private companion object {
        fun initial(
            url: String,
            session: SessionStore,
        ): AuthorizeState {
            val request = AuthorizeRequest.parse(url) ?: return AuthorizeState()
            return AuthorizeState(
                app = request.appName,
                destination =
                    request.redirectUri
                        .takeIf { it.startsWith("https://") }
                        ?.substringAfter("://")
                        ?.substringBefore('/'),
                me = session.me,
            )
        }
    }
}
