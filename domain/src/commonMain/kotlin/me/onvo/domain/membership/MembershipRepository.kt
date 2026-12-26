package me.onvo.domain.membership

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value

/**
 * The plan of this account and what it opens. This app sells nothing: a plan bought on another
 * device or on the web works here too, and [refresh] is all there is to do.
 */
interface MembershipRepository {
    /** The last known plan stays while the server can not be reached, also after a restart. */
    val status: StateFlow<LoadState<MembershipStatus>>

    /** Without [force] an answer of the last minute is enough. */
    suspend fun refresh(force: Boolean = true): AppResult<MembershipStatus, AppError>

    /** Verifies a StoreKit 2 JWS with `POST /v3/subscriptions/apple` and updates status. */
    suspend fun linkApplePurchase(signedTransaction: String): AppResult<MembershipStatus, AppError> =
        AppResult.failure(AppError.Unknown(IllegalStateException("Apple billing not configured")))

    /** Verifies a Google Play purchase token with `POST /v3/subscriptions/google` and updates status. */
    suspend fun linkGooglePurchase(purchaseToken: String): AppResult<MembershipStatus, AppError> =
        AppResult.failure(AppError.Unknown(IllegalStateException("Google Play billing not configured")))
}

/** Null without a paid plan, and while nothing is known. */
val MembershipRepository.tier: Membership? get() = status.value.value?.tier
val MembershipRepository.limits: MembershipLimits get() = status.value.value?.limits ?: MembershipLimits()

fun MembershipRepository.has(benefit: PlanBenefit): Boolean = benefit.isIn(tier)
