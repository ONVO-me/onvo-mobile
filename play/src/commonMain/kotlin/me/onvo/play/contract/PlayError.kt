package me.onvo.play.contract

import kotlin.time.Duration
import kotlinx.coroutines.CopyableThrowable
import kotlinx.coroutines.ExperimentalCoroutinesApi

/**
 * A refusal from the play service or from the client's own checks. [code] uses the same words
 * as the JavaScript SDK, so games and screens can rely on them.
 *
 * A cancelled coroutine throws `CancellationException` as usual, never this.
 */
@OptIn(ExperimentalCoroutinesApi::class)
data class PlayError(
    val code: String,
    /** HTTP status, when the answer came from the service. */
    val status: Int? = null,
    val retryAfter: Duration? = null,
    /** Place in line, for `room_queued`. */
    val queuePosition: Int? = null,
) : Exception(code),
    CopyableThrowable<PlayError> {
    // Coroutines would copy only the code and lose the rest.
    override fun createCopy(): PlayError? = null

    companion object {
        val cancelled get() = PlayError("cancelled")
        val offline get() = PlayError("offline")
        val timeout get() = PlayError("timeout")
        val sessionChanged get() = PlayError("session_changed")
        val validationFailed get() = PlayError("validation_failed")
        val connectionLost get() = PlayError("connection_lost")
        val serviceUnavailable get() = PlayError("service_unavailable")
    }
}
