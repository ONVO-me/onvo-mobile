package me.onvo.composeApp.play

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.http.StorageKeys
import me.onvo.data.session.accountOf
import me.onvo.domain.session.SessionGeneration
import me.onvo.feature.player.session.PlayAccount
import me.onvo.platform.storage.SecureStorage
import me.onvo.play.network.GuestPass

/** The sign-in of the app, as the game engine sees it. */
internal class MemberPlayAccount(
    private val storage: SecureStorage,
    private val api: Api,
    private val dispatchers: DispatcherProvider,
) : PlayAccount {
    private val readAccount = accountOf(storage)

    /** Every sign-in and sign-out starts a new generation, and a new token does not. */
    override suspend fun sessionID(): String? = accessToken()?.let { SessionGeneration.current.toString() }

    override suspend fun accountID(): String? = withContext(dispatchers.io) { readAccount() }

    override suspend fun accessToken(): String? =
        withContext(dispatchers.io) { storage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() } }

    /** The client of the API renews an old token by itself, together with everybody else who needs one. */
    override suspend fun refreshAccessToken(): String? {
        api.send(ApiRequest.get("auth/status"))
        return accessToken()
    }

    override val changes: Flow<Unit> = SessionGeneration.state.drop(1).map { }

    override val guestPass =
        GuestPass(
            load = { withContext(dispatchers.io) { storage.getString(GUEST) } },
            save = { pass ->
                withContext(dispatchers.io) { if (pass == null) storage.remove(GUEST) else storage.putString(GUEST, pass) }
            },
        )

    private companion object {
        const val GUEST = "play.guest"
    }
}
