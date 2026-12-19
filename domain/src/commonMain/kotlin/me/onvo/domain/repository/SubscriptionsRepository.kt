package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** Subscription billing plan identifier matching `/v3/subscriptions`. */
enum class SubscriptionPlan(
    val wire: String,
) {
    Monthly("plus_monthly"),
    Annual("plus_annual"),
}

/** Caller's onvo Plus subscription snapshot from `GET /v3/subscriptions/me`. */
data class PlusStatus(
    val plusActive: Boolean = false,
    val appleAvailable: Boolean = false,
    val plan: String? = null,
    val state: String? = null,
    val provider: String? = null,
    val currentPeriodEnd: String? = null,
)

/** onvo Plus subscriptions (`subscriptions/me`, `subscriptions/portal`, `subscriptions/apple`). */
interface SubscriptionsRepository {
    suspend fun me(): AppResult<PlusStatus, AppError>

    suspend fun portal(): AppResult<String, AppError>

    suspend fun linkAppleTransaction(signedTransaction: String): AppResult<PlusStatus, AppError>
}
