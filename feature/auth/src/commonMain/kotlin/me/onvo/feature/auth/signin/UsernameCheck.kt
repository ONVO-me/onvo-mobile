package me.onvo.feature.auth.signin

import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthRules

/**
 * Says while somebody types whether a username is free. The server allows few of these questions
 * per minute, so it waits for a pause, never asks twice for the same name, and stays silent for a
 * while once the server had enough. Then the next step finds out.
 */
internal class UsernameCheck(
    private val auth: AuthRepository,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val onStatus: (username: String, status: NameStatus) -> Unit,
) {
    private val known = mutableMapOf<String, Boolean>()
    private var quietUntil = Instant.DISTANT_PAST
    private var asking: Job? = null

    fun typed(text: String) {
        asking?.cancel()
        val username = AuthRules.identifier(text)
        val isTaken = known[username.lowercase()]
        when {
            !AuthRules.isUsername(username) -> onStatus(text, NameStatus.Unknown)
            isTaken != null -> onStatus(text, if (isTaken) NameStatus.Taken else NameStatus.Free)
            clock.now() < quietUntil -> onStatus(text, NameStatus.Unknown)
            else -> {
                onStatus(text, NameStatus.Unknown)
                asking = scope.launch {
                    delay(PAUSE)
                    onStatus(text, NameStatus.Checking)
                    onStatus(text, look(username))
                }
            }
        }
    }

    private suspend fun look(username: String): NameStatus =
        when (val answer = auth.exists(username)) {
            is AppResult.Success -> {
                learn(username, answer.value)
                if (answer.value) NameStatus.Taken else NameStatus.Free
            }
            is AppResult.Failure -> {
                if (answer.error is AppError.Network.RateLimited) quietUntil = clock.now() + QUIET
                NameStatus.Unknown
            }
        }

    /** True, false, or null when nobody asked yet. */
    fun isTaken(username: String): Boolean? = known[username.lowercase()]

    fun learn(username: String, isTaken: Boolean) {
        known[username.lowercase()] = isTaken
    }

    fun stop() {
        asking?.cancel()
    }

    private companion object {
        val PAUSE = 600.milliseconds
        val QUIET = 60.seconds
    }
}
