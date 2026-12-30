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
import kotlin.coroutines.cancellation.CancellationException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    private val _giftProducts = MutableStateFlow<List<GiftBillingProduct>>(emptyList())
    override val giftProducts: StateFlow<List<GiftBillingProduct>> = _giftProducts.asStateFlow()

    @Volatile private var cachedGiftDetails: Map<Int, ProductDetails> = emptyMap()

    private val _entitled = MutableStateFlow(false)
    override val entitled: StateFlow<Boolean> = _entitled.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    override val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    private val _entitlementEnvironment = MutableStateFlow<BillingEnvironment?>(null)
    override val entitlementEnvironment: StateFlow<BillingEnvironment?> = _entitlementEnvironment.asStateFlow()

    @Volatile private var tokenVerifier: (suspend (String) -> Boolean)? = null
    @Volatile private var cachedDetails: ProductDetails? = null
    @Volatile private var pendingPurchaseCont: CancellableContinuation<BillingPurchaseResult>? = null

    private val connectLock = Mutex()
    private val purchaseLock = Mutex()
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

    private suspend fun ensureConnected(): BillingClient? = connectLock.withLock {
        val bc = getOrCreateClient() ?: return@withLock null
        if (bc.isReady) return@withLock bc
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
        if (connected) bc else null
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

    override suspend fun loadGiftProducts() {
        val bc = ensureConnected() ?: return
        val productList =
            OnvoProductIds.GOOGLE_GIFTS.values.map { id ->
                QueryProductDetailsParams.Product
                    .newBuilder()
                    .setProductId(id)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }
        val query = QueryProductDetailsParams.newBuilder().setProductList(productList).build()
        val detailsList =
            suspendCancellableCoroutine { cont ->
                bc.queryProductDetailsAsync(query) { result, list ->
                    if (!cont.isActive) return@queryProductDetailsAsync
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) cont.resume(list) else cont.resume(emptyList())
                }
            }
        val byMonths = mutableMapOf<Int, ProductDetails>()
        val mapped =
            detailsList.mapNotNull { details ->
                val months = OnvoProductIds.googleGiftMonths(details.productId) ?: return@mapNotNull null
                val offer = details.oneTimePurchaseOfferDetails ?: return@mapNotNull null
                byMonths[months] = details
                GiftBillingProduct(
                    months = months,
                    productId = details.productId,
                    displayPrice = offer.formattedPrice,
                    priceMicros = offer.priceAmountMicros,
                )
            }.sortedBy { it.months }
        cachedGiftDetails = byMonths
        _giftProducts.value = mapped
    }

    override suspend fun purchaseGift(
        months: Int,
        orderId: String,
    ): BillingPurchaseResult = purchaseLock.withLock {
        val bc = ensureConnected() ?: return@withLock BillingPurchaseResult.Failed("Google Play Billing unavailable")
        if (cachedGiftDetails[months] == null) loadGiftProducts()
        val details = cachedGiftDetails[months] ?: return@withLock BillingPurchaseResult.Failed("Gift product not available")
        val activity = AndroidActivityHolder.current() ?: return@withLock BillingPurchaseResult.Failed("No active window")
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()
        val flowParams =
            BillingFlowParams
                .newBuilder()
                .setProductDetailsParamsList(listOf(productParams))
                .setObfuscatedAccountId(orderId)
                .build()
        suspendCancellableCoroutine<BillingPurchaseResult> { cont ->
            pendingPurchaseCont = cont
            cont.invokeOnCancellation {
                if (pendingPurchaseCont === cont) pendingPurchaseCont = null
            }
            scope.launch(Dispatchers.Main) {
                val launchResult = bc.launchBillingFlow(activity, flowParams)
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

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): BillingPurchaseResult = purchaseLock.withLock {
        val bc = ensureConnected() ?: return@withLock BillingPurchaseResult.Failed("Google Play Billing unavailable")
        if (cachedDetails == null) loadProducts()
        val details = cachedDetails ?: return@withLock BillingPurchaseResult.Failed("Product not available")
        val targetPeriod = if (productId == OnvoProductIds.ANNUAL) BillingPeriod.Annual else BillingPeriod.Monthly
        val offerToken =
            _products.value.firstOrNull { it.period == targetPeriod }?.offerToken
                ?: return@withLock BillingPurchaseResult.Failed("Subscription offer not found")
        val activity = AndroidActivityHolder.current() ?: return@withLock BillingPurchaseResult.Failed("No active window")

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

        suspendCancellableCoroutine<BillingPurchaseResult> { cont ->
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
                val isGift = purchase.products.any { OnvoProductIds.googleGiftMonths(it) != null }
                if (isGift) {
                    // Gift consumables are delivered & consumed by the server via `gifts.deliver(...)`.
                    if (cont?.isActive == true) {
                        cont.resume(
                            BillingPurchaseResult.Success(
                                productId = purchase.products.firstOrNull().orEmpty(),
                                jwsRepresentation = token,
                            ),
                        )
                    }
                    return
                }
                scope.launch {
                    val verified =
                        try {
                            tokenVerifier?.invoke(token) == true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            false
                        }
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
                val ok =
                    try {
                        tokenVerifier?.invoke(p.purchaseToken) == true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        false
                    }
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
