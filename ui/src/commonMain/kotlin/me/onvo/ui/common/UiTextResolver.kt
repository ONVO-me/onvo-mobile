package me.onvo.ui.common

import androidx.compose.runtime.Composable
import me.onvo.core.ui.UiText

/** Composable resolver bound to [LocalOnvoStrings]. */
@Composable
fun UiText.asString(): String = resolve(LocalOnvoStrings.current)

/**
 * Non-composable resolver backed by the active [OnvoI18n.current] table.
 * Callable from coroutine callbacks (e.g. `ObserveAsEvents` -> toast).
 */
fun UiText.resolve(): String = resolve(OnvoI18n.current)

/**
 * Resolves [UiText] against [strings].
 * - [UiText.DynamicString] returns its raw value.
 * - [UiText.Resource] looks up `resourceKey` (mapping legacy `error_*` keys when needed)
 *   and interpolates any positional `{0}`, `{1}` or `Pair<String, Any?>` arguments.
 */
fun UiText.resolve(strings: OnvoStrings): String =
    when (this) {
        is UiText.DynamicString -> value
        is UiText.Resource -> {
            val mappedKey = legacyKeyMap[resourceKey] ?: resourceKey
            val resolved = strings[mappedKey]
            val base = if (resolved == mappedKey) legacyFallbackEn[resourceKey] ?: resolved else resolved
            if (args.isEmpty()) {
                base
            } else {
                var result = base
                var substituted = false
                args.forEachIndexed { index, arg ->
                    if (arg is Pair<*, *>) {
                        val token = "{${arg.first}}"
                        if (result.contains(token)) {
                            result = result.replace(token, arg.second?.toString().orEmpty())
                            substituted = true
                        }
                    } else {
                        val token = "{$index}"
                        if (result.contains(token)) {
                            result = result.replace(token, arg.toString())
                            substituted = true
                        }
                    }
                }
                if (substituted) result else args.joinToString(prefix = "$base (", postfix = ")")
            }
        }
    }

private val legacyKeyMap =
    mapOf(
        "error_invalid_credentials" to "auth.login.errorCredentials",
        "error_no_connection" to "toast.networkError",
        "error_generic" to "common.error",
        "error_send_failed" to "reply.failed",
        "error_reset_failed" to "auth.reset.errorGeneric",
    )

private val legacyFallbackEn =
    mapOf(
        "error_invalid_credentials" to "Check your username and password, then try again.",
        "error_account_locked" to "This account is currently unavailable.",
        "error_session_expired" to "Please sign in again.",
        "error_no_connection" to "Couldn't connect. Check your connection and try again.",
        "error_timeout" to "The request took too long. Please try again.",
        "error_server" to "The server couldn't complete this request. Please try again.",
        "error_generic" to "Something went wrong. Please try again.",
        "error_user_not_found" to "Couldn't load this profile. Please try again.",
        "error_send_failed" to "Couldn't send. Your draft is still here—try again.",
        "error_report_failed" to "Couldn't submit this report. Please try again.",
        "error_signup_failed" to "Couldn't create the account. Check your details and try again.",
        "error_reset_failed" to "Couldn't reset the password. Check the code and try again.",
    )
