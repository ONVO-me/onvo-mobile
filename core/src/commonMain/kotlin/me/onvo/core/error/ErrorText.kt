package me.onvo.core.error

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import me.onvo.core.text.Strings
import me.onvo.core.ui.UiText

/** The few things that can go wrong, as far as a reader cares. Each has a title, a sentence and a short line. */
enum class FailureKind(
    private val key: String,
) {
    Offline("offline"),
    Unreachable("unreachable"),
    Forbidden("forbidden"),
    NotFound("notFound"),
    RateLimited("rateLimited"),
    RegionBlocked("regionBlocked"),
    Server("server"),
    SignedOut("signedOut"),
    Suspended("suspended"),
    PlanRequired("planRequired"),
    Other("other"),
    ;

    /** For an error state that fills a screen. */
    val titleKey: String get() = "ui.failure.$key.title"
    val messageKey: String get() = "ui.failure.$key.message"

    /** One line for a toast or below a field. */
    val shortKey: String get() = "ui.failure.$key.short"
}

val AppError.kind: FailureKind
    get() =
        when (this) {
            is AppError.Network.NoConnection -> FailureKind.Offline
            is AppError.Network.Timeout -> FailureKind.Unreachable
            is AppError.Network.ServerError, is AppError.Network.Serialization -> FailureKind.Server
            is AppError.Network.RateLimited -> FailureKind.RateLimited
            is AppError.Network.RegionBlocked -> FailureKind.RegionBlocked
            is AppError.Network.PlanRequired -> FailureKind.PlanRequired
            is AppError.Network.ClientError ->
                when (statusCode) {
                    403 -> FailureKind.Forbidden
                    404, 410 -> FailureKind.NotFound
                    else -> FailureKind.Other
                }
            is AppError.Local.NotFound -> FailureKind.NotFound
            is AppError.Auth.SessionExpired -> FailureKind.SignedOut
            is AppError.Auth.AccountLocked -> FailureKind.Suspended
            else -> FailureKind.Other
        }

/** The key of the one-line text for this error. */
val AppError.textKey: String
    get() =
        when (this) {
            is AppError.Auth.InvalidCredentials -> "errors.credentials"
            is AppError.Auth.EmailAlreadyTaken -> "errors.emailTaken"
            is AppError.Auth.UsernameAlreadyTaken -> "errors.usernameTaken"
            is AppError.Auth.WeakPassword -> "errors.weakPassword"
            is AppError.Auth.OAuthFailed -> "errors.provider"
            is AppError.Auth.NotSupportedOnPlatform, is AppError.NotAvailableOnPlatform -> "errors.unsupported"
            is AppError.Local.DiskFull -> "errors.diskFull"
            is AppError.Validation -> "errors.invalid"
            is AppError.Network.Conflict -> "errors.conflict"
            is AppError.Network.PlanRequired ->
                when (reason) {
                    PlanReason.Storage -> "errors.plan.storage"
                    PlanReason.MonthlyUploads -> "errors.plan.uploads"
                    PlanReason.Stories -> "errors.plan.stories"
                    PlanReason.Voice -> "errors.plan.voice"
                    PlanReason.Creator -> "errors.plan.creator"
                    PlanReason.Plus -> kind.shortKey
                }
            is AppError.Network.ClientError ->
                when (statusCode) {
                    413 -> "errors.tooLarge"
                    400, 422 -> "errors.invalid"
                    else -> kind.shortKey
                }
            else -> kind.shortKey
        }

/** What to tell somebody in one line, in a toast or below a field. */
fun AppError.message(): UiText = UiText.Resource(textKey)

/** The same line in the language of the app, for code without a composition. */
fun AppError.text(): String = Strings.text(textKey)

/** The server could not be reached at all, so an old answer or a later attempt makes sense. */
val AppError.isOffline: Boolean get() = this is AppError.Network.NoConnection || this is AppError.Network.Timeout

/** The HTTP status, null when no answer came. */
val AppError.status: Int?
    get() =
        refusal?.status ?: when (this) {
            is AppError.Network.ClientError -> statusCode
            is AppError.Network.ServerError -> statusCode
            is AppError.Network.RateLimited -> 429
            is AppError.Network.RegionBlocked -> 451
            is AppError.Network.Conflict -> 409
            is AppError.Auth.SessionExpired -> 401
            is AppError.Auth.AccountLocked -> 403
            else -> null
        }

val AppError.isNotFound: Boolean get() = status == 404 || status == 410
val AppError.isForbidden: Boolean get() = status == 403

/** Trying the same thing again can work without any change. */
val AppError.isTemporary: Boolean
    get() = isOffline || this is AppError.Network.ServerError || this is AppError.Network.RateLimited

val AppError.planReason: PlanReason? get() = (this as? AppError.Network.PlanRequired)?.reason
val AppError.serverMessage: String? get() = refusal?.message
val AppError.field: String? get() = refusal?.field
val AppError.retryAfter: Duration?
    get() = refusal?.retryAfter ?: (this as? AppError.Network.RateLimited)?.retryAfterSeconds?.seconds
