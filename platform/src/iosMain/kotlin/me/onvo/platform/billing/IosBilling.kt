package me.onvo.platform.billing

import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** Swift-friendly void completion callback (avoids Kotlin/ObjC suspend bridging quirks). */
interface IosBillingVoidCallback {
    fun onComplete()
}

/** Swift-friendly boolean completion callback (avoids KotlinBoolean boxing in closures). */
interface IosBillingBoolCallback {
    fun onResult(value: Boolean)
}

/** Swift-friendly purchase result callback implemented in Kotlin and invoked by `StoreKitBridge.swift`. */
interface IosBillingPurchaseCallback {
    fun onSuccess(
        productId: String,
        jwsRepresentation: String,
    )

    fun onPending()

    fun onCancelled()

    fun onFailed(message: String)
}

/**
 * Implemented by app-scoped `StoreKitBridge.swift` in `iosApp` and registered at launch via
 * [IosBillingBridge.registerHost] so `Transaction.updates` is active from app launch.
 */
interface IosBillingHost {
    fun loadProducts(callback: IosBillingVoidCallback)

    fun purchase(
        productId: String,
        userId: String?,
        callback: IosBillingPurchaseCallback,
    )

    fun restore(callback: IosBillingBoolCallback)

    fun showManageSubscriptions(callback: IosBillingVoidCallback)

    fun reconcilePendingEntitlements(callback: IosBillingVoidCallback)
}

/**
 * Singleton Kotlin <-> Swift StoreKit 2 bridge.
 */
object IosBillingBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    internal var host: IosBillingHost? = null
        private set

    internal var jwsVerifier: (suspend (String) -> Boolean)? = null

    private val _products = MutableStateFlow<List<BillingProduct>>(emptyList())
    val products: StateFlow<List<BillingProduct>> = _products.asStateFlow()

    private val _entitled = MutableStateFlow(false)
    val entitled: StateFlow<Boolean> = _entitled.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    private val _entitlementEnvironment = MutableStateFlow<BillingEnvironment?>(null)
    val entitlementEnvironment: StateFlow<BillingEnvironment?> = _entitlementEnvironment.asStateFlow()

    fun registerHost(host: IosBillingHost) {
        this.host = host
    }

    fun updateProducts(
        products: List<BillingProduct>,
        loadFailed: Boolean,
    ) {
        _products.value = products
        _loadFailed.value = loadFailed
    }

    fun updateEntitlement(
        entitled: Boolean,
        environmentName: String?,
    ) {
        _entitled.value = entitled
        _entitlementEnvironment.value =
            if (!entitled) {
                null
            } else {
                when (environmentName?.lowercase()) {
                    "production" -> BillingEnvironment.Production
                    "sandbox" -> BillingEnvironment.Sandbox
                    "xcode" -> BillingEnvironment.Xcode
                    else -> BillingEnvironment.Unknown
                }
            }
    }

    /**
     * Called by `StoreKitBridge.swift` for every verified StoreKit 2 transaction BEFORE calling
     * `await transaction.finish()`. Returns `true` via [callback] only when `POST subscriptions/apple`
     * succeeds with 2xx.
     */
    fun verifyJws(
        jwsRepresentation: String,
        callback: IosBillingBoolCallback,
    ) {
        val verifier = jwsVerifier
        if (verifier == null) {
            callback.onResult(false)
            return
        }
        scope.launch {
            val accepted = runCatching { verifier(jwsRepresentation) }.getOrDefault(false)
            callback.onResult(accepted)
        }
    }
}

class IosBillingManager : BillingManager {
    override val isAvailable: Boolean = true
    override val products: StateFlow<List<BillingProduct>> = IosBillingBridge.products
    override val entitled: StateFlow<Boolean> = IosBillingBridge.entitled
    override val loadFailed: StateFlow<Boolean> = IosBillingBridge.loadFailed
    override val entitlementEnvironment: StateFlow<BillingEnvironment?> = IosBillingBridge.entitlementEnvironment

    override fun setJwsVerifier(verifier: suspend (jwsRepresentation: String) -> Boolean) {
        IosBillingBridge.jwsVerifier = verifier
    }

    override suspend fun loadProducts() {
        val host = IosBillingBridge.host ?: return
        suspendCancellableCoroutine { cont ->
            host.loadProducts(
                object : IosBillingVoidCallback {
                    override fun onComplete() {
                        if (cont.isActive) cont.resume(Unit)
                    }
                },
            )
        }
    }

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): BillingPurchaseResult {
        val host =
            IosBillingBridge.host
                ?: return BillingPurchaseResult.Failed("StoreKit host is not registered")
        return suspendCancellableCoroutine { cont ->
            host.purchase(
                productId = productId,
                userId = userId,
                callback =
                    object : IosBillingPurchaseCallback {
                        override fun onSuccess(
                            productId: String,
                            jwsRepresentation: String,
                        ) {
                            if (cont.isActive) {
                                cont.resume(BillingPurchaseResult.Success(productId, jwsRepresentation))
                            }
                        }

                        override fun onPending() {
                            if (cont.isActive) cont.resume(BillingPurchaseResult.Pending)
                        }

                        override fun onCancelled() {
                            if (cont.isActive) cont.resume(BillingPurchaseResult.Cancelled)
                        }

                        override fun onFailed(message: String) {
                            if (cont.isActive) cont.resume(BillingPurchaseResult.Failed(message))
                        }
                    },
            )
        }
    }

    override suspend fun restore(): Boolean {
        val host = IosBillingBridge.host ?: return false
        return suspendCancellableCoroutine { cont ->
            host.restore(
                object : IosBillingBoolCallback {
                    override fun onResult(value: Boolean) {
                        if (cont.isActive) cont.resume(value)
                    }
                },
            )
        }
    }

    override suspend fun showManageSubscriptions() {
        val host = IosBillingBridge.host ?: return
        suspendCancellableCoroutine { cont ->
            host.showManageSubscriptions(
                object : IosBillingVoidCallback {
                    override fun onComplete() {
                        if (cont.isActive) cont.resume(Unit)
                    }
                },
            )
        }
    }

    override suspend fun reconcilePendingEntitlements() {
        val host = IosBillingBridge.host ?: return
        suspendCancellableCoroutine { cont ->
            host.reconcilePendingEntitlements(
                object : IosBillingVoidCallback {
                    override fun onComplete() {
                        if (cont.isActive) cont.resume(Unit)
                    }
                },
            )
        }
    }
}

actual class BillingManagerFactory {
    actual fun create(): BillingManager = IosBillingManager()
}
