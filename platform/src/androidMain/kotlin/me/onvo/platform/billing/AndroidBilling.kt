package me.onvo.platform.billing

import android.content.Intent
import android.net.Uri
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder
import me.onvo.platform.system.AndroidActivityHolder

/**
 * Google Play Billing v7 implementation matching `apps/api/BILLING.md` and `google-billing.ts`:
 * - Subscription product `onvo_plus` with base plans `monthly` and `annual`.
 * - Sets `obfuscatedAccountId` to [billingAccountTokenUuid] so the server binds purchases to the
 *   exact ONVO user ID.
 * - Submits the purchase token to `POST /v3/subscriptions/google` via [tokenVerifier]; the backend
 *   verifies with Google Play and acknowledges after granting Plus.
 */
class AndroidBillingManager : BillingManager, PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val isAvailable: Boolean = true
    override val platform: BillingPlatform = BillingPlatform.GooglePlay

    private val _products = MutableStateFlow<List<BillingProduct>>(emptyList())
    override val products: StateFlow<List<BillingProduct>> = _products.asStateFlow()

    private val _entitled = MutableStateFlow(false)
    override val entitled: StateFlow<Boolean> = _entitled.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    override val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    private val _entitlementEnvironment = MutableStateFlow<BillingEnvironment?>(null)
    override val entitlementEnvironment: StateFlow<BillingEnvironment?> = _entitlementEnvironment.asStateFlow()

    @Volatile private var tokenVerifier: (suspend (String) -> Boolean)? = null
    @Volatile private var cachedDetails: ProductDetails? = null
    @Volatile private var pendingPurchaseCont: CancellableContinuation<BillingPurchaseResult>? = null

    private var client: BillingClient? = null

    override fun setJwsVerifier(verifier: suspend (tokenOrJws: String) -> Boolean) {
        tokenVerifier = verifier
    }

    private fun getOrCreateClient(): BillingClient? {
        val existing = client
        if (existing != null) return existing
        val ctx = AppContextHolder.peek() ?: return null
        return BillingClient
            .newBuilder(ctx)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams
                    .newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build(),
            ).build()
            .also { client = it }
    }

    private suspend fun ensureConnected(): BillingClient? {
        val bc = getOrCreateClient() ?: return null
        if (bc.isReady) return bc
        val connected =
            suspendCancellableCoroutine { cont ->
                bc.startConnection(
                    object : BillingClientStateListener {
                        override fun onBillingSetupFinished(result: BillingResult) {
                            if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                        }

                        override fun onBillingServiceDisconnected() {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                )
            }
        return if (connected) bc else null
    }

    override suspend fun loadProducts() {
        val bc = ensureConnected()
        if (bc == null) {
            _loadFailed.value = true
            return
        }
        val query =
            QueryProductDetailsParams
                .newBuilder()
                .setProductList(
                    listOf(
                        QueryProductDetailsParams.Product
                            .newBuilder()
                            .setProductId(OnvoProductIds.GOOGLE_SUBSCRIPTION_ID)
                            .setProductType(BillingClient.ProductType.SUBS)
                            .build(),
                    ),
                ).build()
        val detailsList =
            suspendCancellableCoroutine { cont ->
                bc.queryProductDetailsAsync(query) { result, list ->
                    if (!cont.isActive) return@queryProductDetailsAsync
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(list)
                    } else {
                        cont.resume(emptyList())
                    }
                }
            }
        val sub = detailsList.firstOrNull { it.productId == OnvoProductIds.GOOGLE_SUBSCRIPTION_ID }
        cachedDetails = sub
        val offers = sub?.subscriptionOfferDetails.orEmpty()
        val mapped =
            offers
                .mapNotNull { offer ->
                    val period =
                        when (offer.basePlanId) {
                            OnvoProductIds.GOOGLE_BASE_PLAN_MONTHLY -> BillingPeriod.Monthly
                            OnvoProductIds.GOOGLE_BASE_PLAN_ANNUAL -> BillingPeriod.Annual
                            else -> return@mapNotNull null
                        }
                    val price =
                        offer.pricingPhases.pricingPhaseList
                            .lastOrNull()
                            ?.formattedPrice
                            ?: return@mapNotNull null
                    BillingProduct(
                        id = if (period == BillingPeriod.Annual) OnvoProductIds.ANNUAL else OnvoProductIds.MONTHLY,
                        displayName = sub?.name.orEmpty(),
                        productDescription = sub?.description.orEmpty(),
                        displayPrice = price,
                        period = period,
                        offerToken = offer.offerToken,
                    )
                }.distinctBy { it.period }
                .sortedBy { it.period.ordinal }
        _products.value = mapped
        _loadFailed.value = mapped.isEmpty()
        queryActivePurchases(bc, verify = false)
    }

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): BillingPurchaseResult {
        val bc = ensureConnected() ?: return BillingPurchaseResult.Failed("Google Play Billing unavailable")
        if (cachedDetails == null) loadProducts()
        val details = cachedDetails ?: return BillingPurchaseResult.Failed("Product not available")
        val targetPeriod = if (productId == OnvoProductIds.ANNUAL) BillingPeriod.Annual else BillingPeriod.Monthly
        val offerToken =
            _products.value.firstOrNull { it.period == targetPeriod }?.offerToken
                ?: return BillingPurchaseResult.Failed("Subscription offer not found")
        val activity = AndroidActivityHolder.current() ?: return BillingPurchaseResult.Failed("No active window")

        val productParams =
            BillingFlowParams.ProductDetailsParams
                .newBuilder()
                .setProductDetails(details)
                .setOfferToken(offerToken)
                .build()
        val flowBuilder =
            BillingFlowParams
                .newBuilder()
                .setProductDetailsParamsList(listOf(productParams))
        billingAccountTokenUuid(userId)?.let { flowBuilder.setObfuscatedAccountId(it) }

        return suspendCancellableCoroutine { cont ->
            pendingPurchaseCont = cont
            cont.invokeOnCancellation {
                if (pendingPurchaseCont === cont) pendingPurchaseCont = null
            }
            scope.launch(Dispatchers.Main) {
                val launchResult = bc.launchBillingFlow(activity, flowBuilder.build())
                if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    val active = pendingPurchaseCont
                    pendingPurchaseCont = null
                    if (active != null && active.isActive) {
                        val mapped =
                            if (launchResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
                                BillingPurchaseResult.Cancelled
                            } else {
                                BillingPurchaseResult.Failed(launchResult.debugMessage.ifBlank { "Purchase failed" })
                            }
                        active.resume(mapped)
                    }
                }
            }
        }
    }

    override fun onPurchasesUpdated(
        result: BillingResult,
        purchases: MutableList<Purchase>?,
    ) {
        val cont = pendingPurchaseCont
        pendingPurchaseCont = null
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val purchase = purchases?.firstOrNull()
                if (purchase == null) {
                    if (cont?.isActive == true) cont.resume(BillingPurchaseResult.Failed("Empty purchase"))
                    return
                }
                if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                    if (cont?.isActive == true) cont.resume(BillingPurchaseResult.Pending)
                    return
                }
                val token = purchase.purchaseToken
                scope.launch {
                    val verified = runCatching { tokenVerifier?.invoke(token) == true }.getOrDefault(false)
                    if (verified) {
                        _entitled.value = true
                        _entitlementEnvironment.value = BillingEnvironment.GooglePlay
                    }
                    if (cont?.isActive == true) {
                        cont.resume(
                            BillingPurchaseResult.Success(
                                productId = purchase.products.firstOrNull() ?: OnvoProductIds.GOOGLE_SUBSCRIPTION_ID,
                                jwsRepresentation = token,
                            ),
                        )
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                if (cont?.isActive == true) cont.resume(BillingPurchaseResult.Cancelled)
            }
            else -> {
                if (cont?.isActive == true) {
                    cont.resume(BillingPurchaseResult.Failed(result.debugMessage.ifBlank { "Google Play error ${result.responseCode}" }))
                }
            }
        }
    }

    override suspend fun restore(): Boolean {
        val bc = ensureConnected() ?: return false
        return queryActivePurchases(bc, verify = true)
    }

    override suspend fun reconcilePendingEntitlements() {
        val bc = ensureConnected() ?: return
        queryActivePurchases(bc, verify = true)
    }

    override suspend fun showManageSubscriptions() = withContext(Dispatchers.Main) {
        val ctx = AndroidActivityHolder.current() ?: AppContextHolder.peek() ?: return@withContext
        val uri =
            Uri.parse(
                "https://play.google.com/store/account/subscriptions" +
                    "?sku=${OnvoProductIds.GOOGLE_SUBSCRIPTION_ID}&package=${ctx.packageName}",
            )
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
        Unit
    }

    private suspend fun queryActivePurchases(
        bc: BillingClient,
        verify: Boolean,
    ): Boolean {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        val purchases =
            suspendCancellableCoroutine { cont ->
                bc.queryPurchasesAsync(params) { result, list ->
                    if (!cont.isActive) return@queryPurchasesAsync
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) cont.resume(list) else cont.resume(emptyList())
                }
            }
        val active = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        var verifiedAny = false
        for (p in active) {
            if (verify || !p.isAcknowledged) {
                val ok = runCatching { tokenVerifier?.invoke(p.purchaseToken) == true }.getOrDefault(false)
                if (ok) verifiedAny = true
            }
        }
        val hasEntitlement = active.isNotEmpty()
        _entitled.value = hasEntitlement
        _entitlementEnvironment.value = if (hasEntitlement) BillingEnvironment.GooglePlay else null
        return verifiedAny || hasEntitlement
    }
}

actual class BillingManagerFactory {
    actual fun create(): BillingManager = AndroidBillingManager()
}
