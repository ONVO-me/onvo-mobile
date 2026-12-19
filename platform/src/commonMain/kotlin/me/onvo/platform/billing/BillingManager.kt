package me.onvo.platform.billing

import kotlinx.coroutines.flow.StateFlow

/**
 * Product IDs configured in App Store Connect (and `Onvo.storekit` for local testing).
 * Exact case MUST match `me.onvo.ONVO.*` and backend `planForProductId`.
 */
object OnvoProductIds {
    const val MONTHLY = "me.onvo.ONVO.Monthly"
    const val ANNUAL = "me.onvo.ONVO.Annual"
    val ALL: List<String> = listOf(MONTHLY, ANNUAL)
}

enum class BillingPeriod {
    Monthly,
    Annual,
}

enum class BillingEnvironment {
    Production,
    Sandbox,
    Xcode,
    Unknown,
}

data class BillingProduct(
    val id: String,
    val displayName: String,
    val productDescription: String,
    val displayPrice: String,
    val period: BillingPeriod,
)

sealed interface BillingPurchaseResult {
    data class Success(
        val productId: String,
        val jwsRepresentation: String,
    ) : BillingPurchaseResult

    data object Pending : BillingPurchaseResult

    data object Cancelled : BillingPurchaseResult

    data object NotSupported : BillingPurchaseResult

    data class Failed(
        val message: String,
    ) : BillingPurchaseResult
}

/**
 * App-scoped subscription billing abstraction.
 * - iOS: StoreKit 2 Swift host (`StoreKitBridge.swift`) listening to `Transaction.updates` from
 *   launch, sending verified JWS to `POST subscriptions/apple` BEFORE calling `transaction.finish()`.
 * - Android & Desktop: status-only stub (`isAvailable = false`) until Play Billing ships.
 */
interface BillingManager {
    val isAvailable: Boolean
    val products: StateFlow<List<BillingProduct>>
    val entitled: StateFlow<Boolean>
    val loadFailed: StateFlow<Boolean>
    val entitlementEnvironment: StateFlow<BillingEnvironment?>

    /**
     * Installs the backend JWS verification callback (wired in DI to `POST subscriptions/apple`).
     * StoreKit 2 only calls `transaction.finish()` when this verifier returns `true`.
     */
    fun setJwsVerifier(verifier: suspend (jwsRepresentation: String) -> Boolean)

    suspend fun loadProducts()

    suspend fun purchase(
        productId: String,
        userId: String?,
    ): BillingPurchaseResult

    suspend fun restore(): Boolean

    suspend fun showManageSubscriptions()

    suspend fun reconcilePendingEntitlements()
}

expect class BillingManagerFactory() {
    fun create(): BillingManager
}
