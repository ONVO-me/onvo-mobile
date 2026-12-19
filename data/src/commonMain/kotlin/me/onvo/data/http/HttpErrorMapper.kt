package me.onvo.data.http

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.statement.HttpResponse
import io.ktor.serialization.JsonConvertException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.crash.CrashReporting
import me.onvo.core.error.AppError

/**
 * Maps caught throwables to [AppError]. Called from every repository's catch block
 * — keeps `:domain` and `:presentation` free of raw exceptions per SPEC.md §10.
 */
fun Throwable.toAppError(): AppError {
    // Never convert coroutine cancellation into a network error — rethrow so structured concurrency
    // works. This single guard fixes every `catch (t: Throwable) { AppResult.failure(t.toAppError()) }`
    // site across the data layer (a cancelled per-screen VM / debounced search no longer surfaces a
    // spurious Network.Unknown failure state).
    if (this is kotlin.coroutines.cancellation.CancellationException) throw this
    return when (this) {
        is ConnectTimeoutException, is SocketTimeoutException -> AppError.Network.Timeout(this)
        is io.ktor.utils.io.errors.IOException -> AppError.Network.NoConnection(this)
        is NoTransformationFoundException, is JsonConvertException -> {
            // M26: a serialization mismatch is a real client/server contract bug, not a transient
            // connectivity blip — report it as a non-fatal (honours the CrashReporter contract for
            // every repo catch site funneling through here).
            CrashReporting.recordException(this, mapOf("source" to "toAppError", "kind" to "serialization"))
            AppError.Network.Serialization(this)
        }
        else -> {
            // M26: unexpected/unclassified throwable being swallowed into a failure result — report
            // it so it isn't silently lost. (Timeout/NoConnection above are expected and stay quiet.)
            CrashReporting.recordException(this, mapOf("source" to "toAppError", "kind" to "unknown"))
            AppError.Network.Unknown(this)
        }
    }
}

/**
 * Maps a non-2xx HTTP response to a more specific [AppError].
 *
 * **onvo-new-api (`/v3`) contract:** failures arrive with a REAL HTTP status and an error envelope
 * `{ "error": { "code": <string>, "message": <string> }, "request_id": <string> }`. When [body] is
 * supplied we map by the `code` FIRST (falling back to the HTTP status), so e.g. a 401
 * `token_expired` and a 401 `unauthorized` both surface as [AppError.Auth.SessionExpired] while a
 * 409 `conflict` surfaces as [AppError.Network.Conflict] carrying the server message.
 *
 * Code → AppError:
 *  - unauthorized / token_expired → [AppError.Auth.SessionExpired]
 *  - forbidden / suspended       → [AppError.Auth.AccountLocked]
 *  - conflict                    → [AppError.Network.Conflict] (message preserved)
 *  - rate_limited                → [AppError.Network.RateLimited]
 *  - region_blocked              → [AppError.Network.RegionBlocked]
 *  - validation_failed           → [AppError.Network.ClientError] (422, message)
 *  - not_found                   → [AppError.Network.ClientError] (404, message)
 *  - invalid_request             → [AppError.Network.ClientError] (status, message)
 *  - 5xx / internal_error / service_unavailable → [AppError.Network.ServerError]
 *
 * Returns null for any 2xx so callers can treat a non-null result as "this is a failure".
 */
fun HttpResponse.toAppErrorOrNull(body: String? = null): AppError? {
    val httpStatus = status.value
    if (httpStatus in 200..299) return null

    val parsed = parseErrorBody(body)
    when (parsed?.code) {
        "unauthorized" -> {
            val details = parsed.details
            when (details?.get("reason")?.jsonPrimitive?.contentOrNull) {
                "no_credentials" ->
                    return AppError.Auth.NoCredentials(
                        supportUrl = details["support_url"]?.jsonPrimitive?.contentOrNull,
                    )
                "oauth_only" -> {
                    val providers =
                        (details["providers"] as? JsonArray)
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
                            .orEmpty()
                    val hasEmail = details["has_email"]?.jsonPrimitive?.booleanOrNull == true
                    return AppError.Auth.OAuthOnly(providers = providers, hasEmail = hasEmail)
                }
                "invalid_password" ->
                    return AppError.Auth.InvalidCredentials(message = parsed.message)
                else -> return AppError.Auth.SessionExpired()
            }
        }
        "token_expired" -> return AppError.Auth.SessionExpired()
        "forbidden", "suspended" -> return AppError.Auth.AccountLocked()
        "conflict" -> return AppError.Network.Conflict(message = parsed.message)
        "rate_limited" -> return AppError.Network.RateLimited()
        "region_blocked" -> return AppError.Network.RegionBlocked()
        "validation_failed" -> return AppError.Network.ClientError(422, parsed.message)
        "not_found" -> return AppError.Network.ClientError(404, parsed.message)
        "invalid_request" -> return AppError.Network.ClientError(httpStatus, parsed.message)
        "service_unavailable", "internal_error" -> return AppError.Network.ServerError(httpStatus)
    }

    // No (or unrecognised) error code — fall back to HTTP-status classification.
    return when {
        httpStatus in 400..499 ->
            when (httpStatus) {
                401 -> AppError.Auth.SessionExpired()
                403 -> AppError.Auth.AccountLocked()
                409 -> AppError.Network.Conflict(message = parsed?.message)
                422 -> AppError.Network.ClientError(422, parsed?.message ?: body)
                429 -> AppError.Network.RateLimited()
                451 -> AppError.Network.RegionBlocked()
                else -> AppError.Network.ClientError(httpStatus, parsed?.message ?: body)
            }
        httpStatus in 500..599 -> AppError.Network.ServerError(httpStatus)
        else -> AppError.Network.Unknown()
    }
}

private val ErrorBodyJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

private class ParsedError(
    val code: String?,
    val message: String?,
    val details: JsonObject? = null,
)

/**
 * Best-effort extraction of `error.code` + `error.message` + `error.details` from the `/v3` error
 * envelope. Tolerant of malformed/empty bodies (returns null) so status-based fallback still applies.
 */
private fun parseErrorBody(body: String?): ParsedError? {
    val raw = body?.takeIf { it.isNotBlank() } ?: return null
    return try {
        val errorObj =
            ErrorBodyJson
                .parseToJsonElement(raw)
                .jsonObject["error"]
                ?.jsonObject ?: return null
        ParsedError(
            code = errorObj["code"]?.jsonPrimitive?.contentOrNull,
            message = errorObj["message"]?.jsonPrimitive?.contentOrNull,
            details = errorObj["details"] as? JsonObject,
        )
    } catch (_: Throwable) {
        null
    }
}
