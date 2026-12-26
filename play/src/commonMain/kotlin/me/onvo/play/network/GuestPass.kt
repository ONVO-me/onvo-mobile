package me.onvo.play.network

import kotlin.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * The one guest of this device. The service ties bans to a signed cookie that it sets with every
 * guest grant, so all grants have to show the same one.
 *
 * Requests stay without a cookie store. Only a call that asks for a guest grant goes through
 * [present], and nothing else ever gets to read the value.
 *
 * @param load reads what `save` was given last. The text is a secret.
 * @param save gets null when there is nothing to keep any more.
 * @param now milliseconds since 1970.
 */
class GuestPass(
    private val load: suspend () -> String?,
    private val save: suspend (String?) -> Unit,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    @Serializable
    private class Pass(
        val value: String,
        /** Milliseconds since 1970. The service moves this forward with every grant. */
        val expires: Long? = null,
    )

    class Answer<out Value>(
        val value: Value,
        /** The `Set-Cookie` header next to it. */
        val setCookie: String?,
    )

    /** Kept here too. When it can not be saved, every grant until the next start would make another guest. */
    private var latest: Pass? = null
    private val state = Mutex()

    /** Held while the first request gets this device its pass. Two at the same time would make two guests. */
    private val firstRequest = Mutex()

    /**
     * Runs one request for a guest grant and remembers the cookie of its answer. A refusal can
     * carry one too, for a guest who is suspended.
     * @param send gets the `Cookie` header, and returns the `Set-Cookie` header next to its answer.
     */
    suspend fun <Value> present(send: suspend (cookie: String?) -> Answer<Value>): Value {
        val pass =
            current() ?: firstRequest.withLock {
                // Somebody may have got it while this call waited.
                current() ?: return exchange(null, send)
            }
        return exchange(pass, send)
    }

    private suspend fun <Value> exchange(
        pass: Pass?,
        send: suspend (cookie: String?) -> Answer<Value>,
    ): Value {
        val answer = send(pass?.let { COOKIE + it.value })
        if (answer.setCookie != null) keep(answer.setCookie)
        return answer.value
    }

    private suspend fun current(): Pass? = state.withLock {
        val pass = latest ?: load()?.let(::read)
        latest = pass?.takeIf(::isValid)
        latest
    }

    private fun read(text: String): Pass? = try {
        PlayCoding.decodeFromString<Pass>(text)
    } catch (_: SerializationException) {
        null
    }

    /** Several cookies arrive joined with commas. The dates between them have commas too. */
    private suspend fun keep(header: String) {
        val start = cookieStart.find(header) ?: return
        val rest = header.substring(start.range.last + 1)
        val parts = rest.substring(0, nextCookie.find(rest)?.range?.first ?: rest.length).split(';').map { it.trim() }
        val age =
            parts
                .drop(1)
                .firstOrNull { it.startsWith("max-age=", ignoreCase = true) }
                ?.substring(8)
                ?.toLongOrNull()
        val pass = Pass(parts[0], age?.let { now() + it.coerceIn(-LONGEST_AGE, LONGEST_AGE) * 1000 })
        state.withLock {
            // The service takes a cookie back by letting it end at once.
            latest = pass.takeIf(::isValid)
            save(latest?.let { PlayCoding.encodeToString(it) })
        }
    }

    private fun isValid(pass: Pass): Boolean {
        // Other characters can not be sent back, and would make every later request fail.
        val isSendable = pass.value.isNotEmpty() && pass.value.all { it in '!'..'~' }
        return isSendable && (pass.expires == null || pass.expires > now())
    }

    private companion object {
        const val COOKIE = "onvo_play_guest="
        const val LONGEST_AGE = 100L * 365 * 24 * 3600
        val cookieStart = Regex("(^|,\\s*)$COOKIE")
        val nextCookie = Regex(",\\s*[^;,=\\s]+=")
    }
}
