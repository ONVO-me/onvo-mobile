package me.onvo.play.session

import me.onvo.play.contract.PlayError

/** Error codes a game may see. Anything else could tell it about the account or the service. */
internal object PageErrors {
    private val storage =
        setOf(
            "offline",
            "group_changed",
            "suspended",
            "conflict",
            "quota_exceeded",
            "rate_limited",
            "validation_failed",
            "unauthorized",
            "forbidden",
            "not_found",
            "session_changed",
            "account_required",
            "invalid_command",
        )

    fun storage(error: Throwable): PlayError {
        val code = (error as? PlayError)?.code
        return PlayError(if (code in storage && code != null) code else "storage_unavailable")
    }

    /** The room's own word for a refusal. */
    fun command(error: Throwable): String = word((error as? PlayError)?.code.orEmpty())

    /**
     * Codes are words like `stale_version`. Text with anything else in it, such as a digit, could
     * be an id or a token and stays here.
     */
    fun word(code: String): String = if (code.length in 1..48 && code.all { it in 'a'..'z' || it == '_' }) code else "unavailable"
}
