package me.onvo.core.error

/**
 * Sealed hierarchy of all errors that can flow across module boundaries.
 * The data layer maps raw [Throwable] to [AppError] at its outer boundary so
 * no `:domain`/`:presentation`/`:ui` code ever sees an unmapped exception.
 *
 * Per SPEC.md §10/§19, this replaces Kotlin stdlib [Result] / raw exceptions
 * for inter-module error signalling.
 */
sealed interface AppError {
    val cause: Throwable?

    /** What the server answered, when it was the server that refused. */
    val refusal: Refusal? get() = null

    /** I/O, transport, or remote-side errors. */
    sealed interface Network : AppError {
        data class NoConnection(
            override val cause: Throwable? = null,
        ) : Network

        data class Timeout(
            override val cause: Throwable? = null,
        ) : Network

        data class ServerError(
            val statusCode: Int,
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        data class ClientError(
            val statusCode: Int,
            val body: String? = null,
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        data class Serialization(
            override val cause: Throwable? = null,
        ) : Network

        /** HTTP 429 — the new onvo-new-api `rate_limited` error code. */
        data class RateLimited(
            val retryAfterSeconds: Long? = null,
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        /** HTTP 451 — the new onvo-new-api `region_blocked` error code. */
        data class RegionBlocked(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        /** HTTP 409 — the new onvo-new-api `conflict` error code (e.g. username/email taken). */
        data class Conflict(
            val message: String? = null,
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        /** Something only a paid plan includes, or a limit that a plan raises. Screens open the plans. */
        data class PlanRequired(
            val reason: PlanReason,
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network

        data class Unknown(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Network
    }

    /** Local-side errors (database, filesystem, settings). */
    sealed interface Local : AppError {
        data class DiskFull(
            override val cause: Throwable? = null,
        ) : Local

        data class NotFound(
            val key: String? = null,
            override val cause: Throwable? = null,
        ) : Local

        data class CorruptedData(
            override val cause: Throwable? = null,
        ) : Local

        data class Unknown(
            override val cause: Throwable? = null,
        ) : Local
    }

    /** Authentication / authorization errors. */
    sealed interface Auth : AppError {
        data class InvalidCredentials(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Auth

        data class SessionExpired(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Auth

        data class AccountLocked(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Auth

        data class EmailAlreadyTaken(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Auth

        data class UsernameAlreadyTaken(
            override val cause: Throwable? = null,
            override val refusal: Refusal? = null,
        ) : Auth

        data class WeakPassword(
            override val cause: Throwable? = null,
        ) : Auth

        data class OAuthCancelled(
            override val cause: Throwable? = null,
        ) : Auth

        data class OAuthFailed(
            val provider: String,
            override val cause: Throwable? = null,
        ) : Auth

        data class NotSupportedOnPlatform(
            val provider: String,
            override val cause: Throwable? = null,
        ) : Auth
    }

    /** Validation errors at the use-case / domain boundary. */
    sealed interface Validation : AppError {
        data class Required(
            val field: String,
            override val cause: Throwable? = null,
        ) : Validation

        data class Format(
            val field: String,
            val pattern: String,
            override val cause: Throwable? = null,
        ) : Validation

        data class TooShort(
            val field: String,
            val min: Int,
            override val cause: Throwable? = null,
        ) : Validation

        data class TooLong(
            val field: String,
            val max: Int,
            override val cause: Throwable? = null,
        ) : Validation
    }

    /** Platform-capability-not-available errors (Desktop, etc.). */
    data class NotAvailableOnPlatform(
        val capability: String,
        val platform: String,
        override val cause: Throwable? = null,
    ) : AppError

    /** Catch-all when nothing more specific applies. */
    data class Unknown(
        override val cause: Throwable? = null,
    ) : AppError
}
