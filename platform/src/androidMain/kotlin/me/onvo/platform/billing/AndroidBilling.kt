package me.onvo.platform.billing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Status-only stub on Android until Google Play Billing is wired on the backend.
 * Subscription status comes from `GET /v3/subscriptions/me` and Stripe web portal.
 */
class AndroidBillingManager : BillingManager {
    override val isAvailable: Boolean = false
    override val products: StateFlow<List<BillingProduct>> = MutableStateFlow<List<BillingProduct>>(emptyList()).asStateFlow()
    override val entitled: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val loadFailed: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val entitlementEnvironment: StateFlow<BillingEnvironment?> = MutableStateFlow<BillingEnvironment?>(null).asStateFlow()

    override fun setJwsVerifier(verifier: suspend (jwsRepresentation: String) -> Boolean) = Unit

    override suspend fun loadProducts() = Unit

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): BillingPurchaseResult = BillingPurchaseResult.NotSupported

    override suspend fun restore(): Boolean = false

    override suspend fun showManageSubscriptions() = Unit

    override suspend fun reconcilePendingEntitlements() = Unit
}

actual class BillingManagerFactory {
    actual fun create(): BillingManager = AndroidBillingManager()
}
