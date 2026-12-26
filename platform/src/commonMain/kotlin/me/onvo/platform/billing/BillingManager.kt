package me.onvo.platform.billing

import kotlinx.coroutines.flow.StateFlow

/**
 * Product IDs configured in App Store Connect (`me.onvo.ONVO.*`) and Google Play Console
 * (`onvo_plus` subscription with base plans `monthly` and `annual`).
 */
object OnvoProductIds {
    const val MONTHLY = "me.onvo.ONVO.Monthly"
    const val ANNUAL = "me.onvo.ONVO.Annual"
    val ALL: List<String> = listOf(MONTHLY, ANNUAL)

    const val GOOGLE_SUBSCRIPTION_ID = "onvo_plus"
    const val GOOGLE_BASE_PLAN_MONTHLY = "monthly"
    const val GOOGLE_BASE_PLAN_ANNUAL = "annual"
}

enum class BillingPeriod {
    Monthly,
    Annual,
}

enum class BillingEnvironment {
    Production,
    Sandbox,
    Xcode,
    GooglePlay,
    Unknown,
}

enum class BillingPlatform {
    AppStore,
    GooglePlay,
    None,
}

data class BillingProduct(
    val id: String,
    val displayName: String,
    val productDescription: String,
    val displayPrice: String,
    val period: BillingPeriod,
    val offerToken: String? = null,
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
 * Formats an ONVO user ID into the deterministic UUID expected by BOTH Apple (`appAccountToken`)
 * and Google Play (`obfuscatedAccountId`) in `apps/api/src/modules/subscriptions/apple.client.ts`.
 */
fun billingAccountTokenUuid(userId: String?): String? {
    val raw = userId?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val numeric = raw.toULongOrNull() ?: return null
    val hex = numeric.toString(16).padStart(12, '0').takeLast(12)
    return "00000000-0000-0000-0000-$hex"
}

/**
 * App-scoped subscription billing abstraction.
 * - iOS: StoreKit 2 Swift host (`StoreKitBridge.swift`) listening to `Transaction.updates` from
 *   launch, sending verified JWS to `POST /v3/subscriptions/apple` BEFORE calling `transaction.finish()`.
 * - Android: Google Play Billing v7 (`BillingClient`) querying `onvo_plus` (`monthly` / `annual`),
 *   sending purchase tokens to `POST /v3/subscriptions/google` (server verifies and acknowledges).
 * - Desktop: status-only stub (`isAvailable = false`).
 */
interface BillingManager {
    val isAvailable: Boolean
    val platform: BillingPlatform
    val products: StateFlow<List<BillingProduct>>
    val entitled: StateFlow<Boolean>
    val loadFailed: StateFlow<Boolean>
    val entitlementEnvironment: StateFlow<BillingEnvironment?>

    /**
     * Installs the backend purchase verification callback:
     * - iOS: `POST /v3/subscriptions/apple` with `signed_transaction` (JWS)
     * - Android: `POST /v3/subscriptions/google` with `purchase_token`
     */
    fun setJwsVerifier(verifier: suspend (tokenOrJws: String) -> Boolean)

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
