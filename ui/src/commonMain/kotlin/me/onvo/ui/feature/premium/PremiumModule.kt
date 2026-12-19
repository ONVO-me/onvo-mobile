package me.onvo.ui.feature.premium

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.billing.BillingPeriod
import me.onvo.platform.billing.BillingPurchaseResult
import me.onvo.presentation.feature.premium.PlusPlan
import me.onvo.presentation.feature.premium.PremiumBillingPort
import me.onvo.presentation.feature.premium.PremiumBillingProduct
import me.onvo.presentation.feature.premium.PremiumBillingPurchaseResult
import me.onvo.presentation.feature.premium.PremiumViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Bridges `:platform`'s [BillingManager] (StoreKit 2 on iOS, status-only on Android/Desktop) to
 * `:presentation`'s [PremiumBillingPort], keeping `:presentation` independent of `:platform`.
 */
internal class PlatformBillingPort(
    private val billingManager: BillingManager,
) : PremiumBillingPort {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val isAvailable: Boolean get() = billingManager.isAvailable

    override val products: StateFlow<List<PremiumBillingProduct>> =
        billingManager.products
            .map { list ->
                list.map { p ->
                    PremiumBillingProduct(
                        id = p.id,
                        displayName = p.displayName,
                        description = p.productDescription,
                        displayPrice = p.displayPrice,
                        plan = if (p.period == BillingPeriod.Monthly) PlusPlan.Monthly else PlusPlan.Annual,
                    )
                }
            }.stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = emptyList(),
            )

    override val entitled: StateFlow<Boolean> get() = billingManager.entitled

    override val loadFailed: StateFlow<Boolean> get() = billingManager.loadFailed

    override suspend fun loadProducts() = billingManager.loadProducts()

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): PremiumBillingPurchaseResult =
        when (val result = billingManager.purchase(productId = productId, userId = userId)) {
            is BillingPurchaseResult.Success -> PremiumBillingPurchaseResult.Success
            BillingPurchaseResult.Pending -> PremiumBillingPurchaseResult.Pending
            BillingPurchaseResult.Cancelled -> PremiumBillingPurchaseResult.Cancelled
            BillingPurchaseResult.NotSupported -> PremiumBillingPurchaseResult.NotSupported
            is BillingPurchaseResult.Failed -> PremiumBillingPurchaseResult.Failed(result.message)
        }

    override suspend fun restore(): Boolean = billingManager.restore()

    override suspend fun showManageSubscriptions() = billingManager.showManageSubscriptions()

    override suspend fun reconcilePendingEntitlements() = billingManager.reconcilePendingEntitlements()
}

/**
 * Koin bindings for the onvo Plus / Premium feature. Included by `@shell` in `AppModules.kt`.
 */
val premiumFeatureModule =
    module {
        single<PremiumBillingPort> { PlatformBillingPort(billingManager = get()) }
        viewModel {
            PremiumViewModel(
                subscriptionsRepository = get(),
                statusRepository = get(),
                billingPort = get(),
                appEvents = get(),
                dispatchers = get(),
            )
        }
    }
