package me.onvo.play.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON

/**
 * The one grant behind every call of a player: lobby, room list, saves and joining. It is limited
 * to this game and is all the play service ever sees of the account.
 */
internal class PlayGrants(
    private val api: PlayAPI,
    private val version: Int?,
    private val sessionID: String?,
    private val identity: PlayIdentity,
    private val time: PlayTime,
) {
    /** The exchange is shared, so a caller that gives up only stops its own waiting. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val state = Mutex()
    private var exchange: Deferred<Result<String>>? = null
    private var blockedUntil: Duration? = null

    /**
     * Runs an operation with the grant. The service checks a grant before it does anything, so an
     * operation refused for a stale grant is safe to repeat once with a new one.
     */
    suspend fun <Value> use(operation: suspend (String) -> Value): Value {
        var mayRetry = true
        while (true) {
            checkSession()
            val current =
                state.withLock {
                    checkBlock()
                    exchange ?: startExchange().also { exchange = it }
                }
            val grant = current.await().getOrThrow()
            checkSession()
            try {
                return operation(grant)
            } catch (refusal: PlayError) {
                note(refusal)
                if (refusal.code !in staleGrant) throw refusal
                // Another caller may have a newer grant already. That one stays.
                state.withLock { if (exchange === current) exchange = null }
                if (!mayRetry || (refusal.status ?: 401) != 401) throw refusal
                mayRetry = false
            }
        }
    }

    /** The player belongs to the sign-in it was opened with, also when that is none. */
    suspend fun checkSession() {
        if (identity.sessionID() != sessionID) throw PlayError.sessionChanged
    }

    // Limits

    /** Every panel shares the limit, so none of them asks again before the time is over. */
    private fun checkBlock() {
        val left = (blockedUntil ?: return) - time.now()
        if (left > Duration.ZERO) throw PlayError("rate_limited", status = 429, retryAfter = left)
    }

    private suspend fun note(error: PlayError) {
        val delay = error.retryAfter ?: return
        if (error.code != "rate_limited" || error.status != 429) return
        val end = time.now() + delay.coerceIn(Duration.ZERO, 60.seconds)
        state.withLock { blockedUntil = maxOf(blockedUntil ?: Duration.ZERO, end) }
    }

    // Exchange

    private fun startExchange(): Deferred<Result<String>> = scope.async {
        try {
            Result.success(if (sessionID == null) guestGrant() else memberGrant())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Noted here, because every caller may have given up by now. Nothing replaces an
            // exchange that still runs, so the failed one is the current one.
            if (error is PlayError) note(error)
            state.withLock { exchange = null }
            // Trouble of the app itself, such as storage it can not read, has no code of its own.
            Result.failure(error as? PlayError ?: PlayError.serviceUnavailable)
        }
    }

    private suspend fun guestGrant() = request("guest", guest = identity.guestPass)

    private suspend fun memberGrant(): String {
        val known = identity.accessToken()
        val token = known ?: refreshedToken() ?: throw PlayError("account_required")
        // The token was read before this check, so it can only belong to this sign-in.
        checkSession()
        try {
            return request("account", token = token)
        } catch (refusal: PlayError) {
            if (refusal.status != 401 || known == null) throw refusal
            val fresh = refreshedToken() ?: throw refusal
            checkSession()
            return request("account", token = fresh)
        }
    }

    private suspend fun refreshedToken(): String? = try {
        identity.refreshAccessToken()
    } catch (error: CancellationException) {
        throw error
    } catch (error: PlayError) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun request(
        kind: String,
        token: String? = null,
        guest: GuestPass? = null,
    ): String {
        val body = RawJSON.objectOf("version" to version?.let { RawJSON.of(it) })
        val answer = api.call(api.endpoint.play(kind), body = body, grant = token, guest = guest)
        return JSONSlices.orNull(answer)?.string("token")?.takeIf { it.isNotEmpty() } ?: throw PlayError.serviceUnavailable
    }

    private companion object {
        val staleGrant = setOf("invalid_grant", "unauthorized")
    }
}
