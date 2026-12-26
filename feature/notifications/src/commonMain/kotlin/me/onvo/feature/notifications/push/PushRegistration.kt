package me.onvo.feature.notifications.push

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.result.isSuccess
import me.onvo.core.state.Backoff
import me.onvo.core.text.Strings
import me.onvo.domain.account.DevicesRepository
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.platform.push.PushTokenProvider

/** Remembers across restarts which account the push token of this device was given to. */
internal interface PushHolder {
    var account: String?
}

/**
 * Keeps the server and the system up to date for as long as the process lives: the token of this
 * device belongs to the login, and alerts leave with it or once they were read elsewhere.
 */
internal class PushRegistration(
    private val session: SessionStore,
    private val tokens: PushTokenProvider,
    private val devices: DevicesRepository,
    private val live: LiveUpdates,
    private val chats: ChatsRepository,
    private val center: AlertCenter,
    private val shade: AlertShade,
    private val holder: PushHolder,
    private val scope: CoroutineScope,
) {
    private enum class Owner { Unknown, Nobody, Member }

    private var job: Job? = null

    fun start() {
        if (job != null) return
        job =
            scope.launch {
                launch { Strings.language.collect { shade.prepare() } }
                launch { center.followOpenChat() }
                session.state
                    .map { state ->
                        when (state) {
                            SessionState.Launching -> Owner.Unknown to null
                            is SessionState.Member -> Owner.Member to state.id
                            else -> Owner.Nobody to null
                        }
                    }.distinctUntilChanged()
                    .collectLatest { (owner, account) ->
                        when (owner) {
                            Owner.Unknown -> Unit
                            Owner.Nobody -> leave()
                            Owner.Member -> stay(account.orEmpty())
                        }
                    }
            }
    }

    private suspend fun stay(account: String) = coroutineScope {
        launch { register(account) }
        launch { chats.direct.state.collect { if (it.isCertain()) center.directAre(it.items) } }
        launch { chats.groups.state.collect { if (it.isCertain()) center.groupsAre(it.items) } }
        launch { live.counts.filterNotNull().collect(center::countsAre) }
        // The same numbers as before the pause are no change, but an alert came in between.
        launch {
            live.changes(AccountTopics.All).collect {
                delay(SETTLING)
                if (live.isConnected.value) live.counts.value?.let(center::countsAre)
            }
        }
    }

    /**
     * The server goes on sending to a token after its login has ended. So a token never outlives
     * its login: the next account gets another one.
     */
    private suspend fun register(account: String) {
        val last = holder.account
        if (last != null && last != account) {
            shade.clear()
            if (!giveUpToken()) return
        }
        tokens.tokenStream().collectLatest { token ->
            // Before the request, because the answer to it can get lost.
            if (token != null) holder.account = account
            untilDone { devices.register(token).isSuccess() }
        }
    }

    private suspend fun leave() {
        shade.clear()
        if (holder.account != null) giveUpToken()
    }

    /** False without a network. The next login or the next start of the app tries again. */
    private suspend fun giveUpToken(): Boolean = untilDone { tokens.forget() }.also { if (it) holder.account = null }

    private suspend fun untilDone(attempt: suspend () -> Boolean): Boolean {
        val pauses = Backoff()
        while (!attempt()) {
            if (pauses.failures >= ATTEMPTS) return false
            delay(pauses.next())
        }
        return true
    }

    /** The server has just said so. Saved rows would clear alerts that are newer than them. */
    private fun PagedState<*>.isCertain() = phase == PagedPhase.Loaded && !isRefreshing && refreshError == null

    private companion object {
        const val ATTEMPTS = 8

        /** The numbers follow shortly after a connection stands. */
        const val SETTLING = 1_500L
    }
}
