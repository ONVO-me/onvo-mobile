package me.onvo.core.error

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The answer of the server to a request it did not accept.
 *
 * [message] is English and written for developers. It may help to tell two reasons apart, but it
 * is never shown. [details] holds texts, numbers, booleans, lists and maps as they came.
 */
data class Refusal(
    val status: Int,
    val code: String,
    val message: String? = null,
    val details: Map<String, Any?> = emptyMap(),
    /** From the `Retry-After` header, else from the details. */
    val retryAfter: Duration? = null,
) {
    /** Why, in one word of the API, such as `story_limit` or `invalid_password`. */
    val reason: String? get() = text("reason")

    /** The part of the request that was not valid: "username" for a schema path "/username". */
    val field: String? get() = text("path")?.trim('/')?.takeIf { it.isNotEmpty() } ?: text("field")

    fun text(key: String): String? = details[key] as? String

    fun number(key: String): Long? = when (val value = details[key]) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }

    fun flag(key: String): Boolean? = details[key] as? Boolean

    fun texts(key: String): List<String> = (details[key] as? List<*>).orEmpty().filterIsInstance<String>()

    fun says(words: String): Boolean = message?.contains(words, ignoreCase = true) == true

    companion object {
        fun retryAfter(
            header: String?,
            details: Map<String, Any?>,
        ): Duration? {
            val seconds = header?.trim()?.toLongOrNull()?.coerceIn(0, 3600)
            if (seconds != null) return (seconds * 1000).milliseconds
            return (details["retryAfterMs"] as? Number)?.toLong()?.takeIf { it > 0 }?.milliseconds
        }
    }
}

/** What a paid plan would change. */
enum class PlanReason {
    /** All storage for pictures is used. */
    Storage,

    /** No uploads left this month. */
    MonthlyUploads,

    /** Several stories at a time, or stories that stay longer. */
    Stories,

    /** Voice in rooms. */
    Voice,

    /** Only the Creator plan has it. */
    Creator,

    /** Anything else that needs Plus. */
    Plus,
}
