package me.onvo.data.http

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.serialization.JsonConvertException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import me.onvo.core.crash.CrashReporting
import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.core.error.Refusal
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.plain

/** The access token could not be renewed for now. The login is still good. */
internal class RefreshUnavailable(
    val status: Int,
    cause: Throwable? = null,
) : IOException("Session refresh temporarily unavailable", cause)

/** Turns what a request threw into an [AppError]. Cancellation is no error and goes on. */
fun Throwable.toAppError(): AppError {
    if (this is CancellationException) throw this
    return when {
        this is RefreshUnavailable -> cause?.toAppError() ?: AppError.Network.ServerError(status, this)
        isTimeout -> AppError.Network.Timeout(this)
        this is IOException || isUnreachable -> AppError.Network.NoConnection(this)
        this is NoTransformationFoundException || this is JsonConvertException || this is SerializationException -> {
            // The app and the server do not understand each other. That is a bug, not a bad connection.
            CrashReporting.recordException(this, mapOf("source" to "toAppError", "kind" to "serialization"))
            AppError.Network.Serialization(this)
        }
        else -> {
            CrashReporting.recordException(this, mapOf("source" to "toAppError", "kind" to "unknown"))
            AppError.Network.Unknown(this)
        }
    }
}

/**
 * What went wrong, for every answer that is not a 2xx. Null for a good one.
 *
 * The code of the API decides, then the HTTP status: 401 stands for an expired token as well as for
 * a wrong password, and 403 for a private page as well as for a suspended account.
 */
fun HttpResponse.toAppErrorOrNull(body: String? = null): AppError? {
    if (status.value in 200..299) return null
    return appError(status.value, body, headers[HttpHeaders.RetryAfter])
}

internal fun appError(
    status: Int,
    body: String?,
    retryAfterHeader: String? = null,
): AppError {
    val refusal = refusal(status, body, retryAfterHeader)
    planReason(refusal)?.let { return AppError.Network.PlanRequired(it, refusal = refusal) }
    return when (refusal.code) {
        "unauthorized", "token_expired" -> AppError.Auth.SessionExpired(refusal = refusal)
        "suspended" -> AppError.Auth.AccountLocked(refusal = refusal)
        "conflict" -> AppError.Network.Conflict(refusal.message, refusal = refusal)
        "rate_limited" -> AppError.Network.RateLimited(refusal.retryAfter?.inWholeSeconds, refusal = refusal)
        "region_blocked" -> AppError.Network.RegionBlocked(refusal = refusal)
        "service_unavailable", "internal_error" -> AppError.Network.ServerError(status, refusal = refusal)
        else ->
            when (status) {
                401 -> AppError.Auth.SessionExpired(refusal = refusal)
                409 -> AppError.Network.Conflict(refusal.message, refusal = refusal)
                429 -> AppError.Network.RateLimited(refusal.retryAfter?.inWholeSeconds, refusal = refusal)
                451 -> AppError.Network.RegionBlocked(refusal = refusal)
                in 400..499 -> AppError.Network.ClientError(status, refusal.message, refusal = refusal)
                in 500..599 -> AppError.Network.ServerError(status, refusal = refusal)
                else -> AppError.Network.Unknown(refusal = refusal)
            }
    }
}

/** The API says in a sentence that a plan is missing, so this goes by its words. */
private fun planReason(refusal: Refusal): PlanReason? = when {
    refusal.code == "voice_plus_required" -> PlanReason.Voice
    refusal.code == "quota_exceeded" -> null
    refusal.status == 402 -> PlanReason.Plus
    refusal.status != 403 -> null
    refusal.says("monthly upload quota") -> PlanReason.MonthlyUploads
    refusal.says("storage quota") || refusal.says("upload quota") -> PlanReason.Storage
    refusal.says("stories require plus") -> PlanReason.Stories
    refusal.says("creator plan is required") -> PlanReason.Creator
    refusal.says("plus required") || refusal.says("require plus") || refusal.says("upgrade to") -> PlanReason.Plus
    else -> null
}

private fun refusal(
    status: Int,
    body: String?,
    retryAfterHeader: String?,
): Refusal {
    val error =
        try {
            (body?.takeIf { it.isNotBlank() }?.let(ApiJson::parseToJsonElement) as? JsonObject)?.get("error")
        } catch (_: IllegalArgumentException) {
            // A proxy in between answers with a page of its own.
            null
        }
    val row = (error as? JsonObject)?.let(::JsonRow)
    val details = (row?.row("details")?.json?.plain() as? Map<*, *>).orEmpty().entries.associate { (key, value) -> key.toString() to value }
    return Refusal(
        status = status,
        code = row?.text("code") ?: fallbackCode(status),
        message = row?.text("message"),
        details = details,
        retryAfter = Refusal.retryAfter(retryAfterHeader, details),
    )
}

private fun fallbackCode(status: Int): String = when (status) {
    400 -> "invalid_request"
    401 -> "unauthorized"
    403 -> "forbidden"
    404 -> "not_found"
    409 -> "conflict"
    413 -> "payload_too_large"
    422 -> "validation_failed"
    429 -> "rate_limited"
    451 -> "region_blocked"
    503 -> "service_unavailable"
    else -> "internal_error"
}

/** The host could not be reached at all, so asking again at once makes no sense. */
private val Throwable.isUnreachable: Boolean
    get() = generateSequence(this) { it.cause }.take(6).any { it::class.simpleName in unreachable }

private val unreachable =
    setOf("UnknownHostException", "UnresolvedAddressException", "ConnectException", "NoRouteToHostException", "ConnectTimeoutException")

private val Throwable.isTimeout: Boolean
    get() = this is ConnectTimeoutException || this is SocketTimeoutException || this is HttpRequestTimeoutException

/** A connection that worked and broke before the answer was complete. */
internal fun Throwable.isDroppedConnection(): Boolean = this is IOException && this !is RefreshUnavailable && !isTimeout && !isUnreachable
