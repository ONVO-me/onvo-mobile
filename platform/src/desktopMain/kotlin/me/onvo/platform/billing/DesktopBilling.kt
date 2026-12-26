package me.onvo.platform.billing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class DesktopBillingManager : BillingManager {
    override val isAvailable: Boolean = false
    override val platform: BillingPlatform = BillingPlatform.None
    override val products: StateFlow<List<BillingProduct>> = MutableStateFlow(emptyList())
    override val entitled: StateFlow<Boolean> = MutableStateFlow(false)
    override val loadFailed: StateFlow<Boolean> = MutableStateFlow(false)
    override val entitlementEnvironment: StateFlow<BillingEnvironment?> = MutableStateFlow(null)

    override fun setJwsVerifier(verifier: suspend (tokenOrJws: String) -> Boolean) = Unit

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
    actual fun create(): BillingManager = DesktopBillingManager()
}
