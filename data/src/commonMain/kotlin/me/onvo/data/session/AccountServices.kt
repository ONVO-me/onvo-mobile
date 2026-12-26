package me.onvo.data.session

import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.data.api.Api
import me.onvo.data.live.HttpEventStreamTransport
import me.onvo.data.live.LiveUpdatesImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.session.SessionStore
import me.onvo.platform.storage.SecureStorage

/** What follows the login of this device, for as long as the app runs. */
class AccountServices(
    http: HttpClient,
    api: Api,
    signals: SessionSignals,
    settings: KvStore,
    storage: SecureStorage,
    dispatchers: DispatcherProvider,
) {
    // One thing at a time, so that none of them needs locks for its own state.
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default.limitedParallelism(1))
    private val account = accountOf(storage)
    private val updates = LiveUpdatesImpl(scope, HttpEventStreamTransport(http), hasLogin = { account() != null })
    private val follower = AccountSession(scope, api, updates, signals, settings, account)

    val live: LiveUpdates get() = updates
    val session: SessionStore get() = follower
    val badges: AccountBadges get() = follower

    fun close() = scope.cancel()
}
