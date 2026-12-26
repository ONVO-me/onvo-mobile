package me.onvo.data.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member

/** Who the shared state of a repository belongs to. */
internal class LoginScope(
    /** Null for guests, and while the app does not know yet. */
    val account: String?,
    /** Somebody has just signed out by themselves. What they left on this device must go. */
    val hasSignedOut: Boolean,
    /** Ends with the login. Runs on the thread of the repository. */
    val scope: CoroutineScope,
    /** False from the moment another account can be signed in, even before the scope has ended. */
    val isCurrent: () -> Boolean,
)

/**
 * Holds the state of one login and replaces all of it when the account changes, so that nothing of
 * one account can show up in another. Use it from the thread of [scope], normally the main thread.
 */
internal class PerLogin<T : Any>(
    private val session: SessionStore,
    /** The account that the stored token names. It changes before the [session] does. */
    private val token: () -> String?,
    private val scope: CoroutineScope,
    private val make: (LoginScope) -> T,
) {
    private var key: Any? = null
    private var login: LoginScope? = null
    private var value: T? = null

    init {
        // Also without a screen that asks: what waits from the last start has to go on.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            combine(session.state, SessionGeneration.state) { _, _ -> }.collect { current }
        }
    }

    /** Never the state of an account that is gone, even right after the change. */
    val current: T
        get() {
            val generation = SessionGeneration.current
            val member =
                session.state.value.member
                    ?.id
            val now = member to generation
            value?.takeIf { key == now }?.let { return it }
            key = now
            // For a moment the session still shows the last account while the token is gone or new.
            val account = member?.takeIf { it == token() }
            val last = login
            last?.scope?.cancel()
            val next =
                LoginScope(
                    account = account,
                    hasSignedOut = hasSignedOut(last),
                    scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job)),
                    isCurrent = { SessionGeneration.current == generation && token() == account },
                )
            login = next
            return make(next).also { value = it }
        }

    /**
     * A login that the server ended leaves everything here. The same account may come back.
     *
     * The session follows the token a moment later, which ends the scope that was about to delete
     * the files. So the next one has to know as well.
     */
    private fun hasSignedOut(last: LoginScope?): Boolean =
        token() == null && session.ended.value == null && last != null && (last.account != null || last.hasSignedOut)
}
