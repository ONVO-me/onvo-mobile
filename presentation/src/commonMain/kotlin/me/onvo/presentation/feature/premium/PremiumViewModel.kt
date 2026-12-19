package me.onvo.presentation.feature.premium

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.AppResult
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.PlusStatus
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.SubscriptionsRepository

/**
 * Presentation-side projection of a store product (bridged from `:platform`'s `BillingManager`
 * inside `ui/feature/premium/PremiumModule.kt`, keeping `:presentation` independent of `:platform`).
 */
data class PremiumBillingProduct(
    val id: String,
    val displayName: String,
    val description: String,
    val displayPrice: String,
    val plan: PlusPlan,
)

sealed interface PremiumBillingPurchaseResult {
    data object Success : PremiumBillingPurchaseResult

    data object Pending : PremiumBillingPurchaseResult

    data object Cancelled : PremiumBillingPurchaseResult

    data object NotSupported : PremiumBillingPurchaseResult

    data class Failed(val message: String) : PremiumBillingPurchaseResult
}

/**
 * Pure presentation port backed by `:platform`'s `BillingManager` (StoreKit 2 on iOS, status-only
 * on Android/Desktop).
 */
interface PremiumBillingPort {
    val isAvailable: Boolean
    val products: StateFlow<List<PremiumBillingProduct>>
    val entitled: StateFlow<Boolean>
    val loadFailed: StateFlow<Boolean>

    suspend fun loadProducts()

    suspend fun purchase(
        productId: String,
        userId: String?,
    ): PremiumBillingPurchaseResult

    suspend fun restore(): Boolean

    suspend fun showManageSubscriptions()

    suspend fun reconcilePendingEntitlements()
}

data class PremiumUiState(
    val status: PlusStatus? = null,
    val selectedPlan: PlusPlan = PlusPlan.Annual,
    val products: List<PremiumBillingProduct> = emptyList(),
    val storeEntitled: Boolean = false,
    val storeLoadFailed: Boolean = false,
    val storeAvailable: Boolean = false,
    val working: Boolean = false,
    val loading: Boolean = true,
) {
    val isActive: Boolean get() = status?.plusActive == true

    val screenState: PremiumScreenState
        get() = PremiumLogic.resolveScreenState(serverPlusActive = isActive, storeEntitled = storeEntitled)

    fun productFor(plan: PlusPlan): PremiumBillingProduct? =
        products.firstOrNull { it.plan == plan || it.id == plan.productId }

    fun displayPrice(plan: PlusPlan): String =
        productFor(plan)?.displayPrice ?: plan.fallbackDisplayPrice

    val canSubscribe: Boolean
        get() = !working &&
            storeAvailable &&
            status?.appleAvailable == true &&
            productFor(selectedPlan) != null
}

sealed interface PremiumEffect {
    data object Activated : PremiumEffect

    data class OpenUrl(val url: String) : PremiumEffect

    data class ErrorKey(val key: String) : PremiumEffect
}

/**
 * ViewModel for `PremiumRoot` and `PremiumSheet` (ports iOS `PremiumView.swift`).
 *
 * - Pre-selects [PlusPlan.Annual].
 * - Server `GET subscriptions/me` (`plusActive`) is the sole source of truth for [PremiumScreenState.Active].
 * - Surfaces [PremiumScreenState.Syncing] when the store reports an entitlement not yet confirmed
 *   by the server, with one-tap reconciliation.
 * - Supports StoreKit 2 purchase + Restore (App Review Guideline 3.1.1) on iOS, status-only mode
 *   on Android/Desktop, and Stripe billing portal fallback when `provider == "stripe"` (or when
 *   native store management is unavailable).
 */
class PremiumViewModel(
    private val subscriptionsRepository: SubscriptionsRepository,
    private val statusRepository: StatusRepository,
    private val billingPort: PremiumBillingPort,
    private val appEvents: AppEvents,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            PremiumUiState(
                products = billingPort.products.value,
                storeEntitled = billingPort.entitled.value,
                storeLoadFailed = billingPort.loadFailed.value,
                storeAvailable = billingPort.isAvailable,
            ),
        )
    val state: StateFlow<PremiumUiState> = _state.asStateFlow()

    private val _effect = Channel<PremiumEffect>(Channel.BUFFERED)
    val effect: Flow<PremiumEffect> = _effect.receiveAsFlow()

    init {
        viewModelScope.launch {
            combine(
                billingPort.products,
                billingPort.entitled,
                billingPort.loadFailed,
            ) { products, entitled, failed ->
                Triple(products, entitled, failed)
            }.collect { (products, entitled, failed) ->
                _state.update {
                    it.copy(
                        products = products,
                        storeEntitled = entitled,
                        storeLoadFailed = failed,
                        storeAvailable = billingPort.isAvailable,
                    )
                }
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val meResult = withContext(dispatchers.io) { subscriptionsRepository.me() }
            val latest = (meResult as? AppResult.Success)?.value
            _state.update { it.copy(status = latest, loading = false) }
            if (latest?.plusActive == true) return@launch

            if (billingPort.isAvailable) {
                billingPort.loadProducts()
                val afterLoad = _state.value
                if (afterLoad.storeLoadFailed || latest?.appleAvailable != true) {
                    _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable"))
                }
                if (afterLoad.screenState == PremiumScreenState.Syncing) {
                    billingPort.reconcilePendingEntitlements()
                    val healed = (withContext(dispatchers.io) { subscriptionsRepository.me() } as? AppResult.Success)?.value
                    if (healed != null) {
                        _state.update { it.copy(status = healed) }
                        if (healed.plusActive) {
                            withContext(dispatchers.io) { statusRepository.refresh() }
                            appEvents.emit(AppEvent.PlusStatusChanged)
                        }
                    }
                }
            }
        }
    }

    fun selectPlan(plan: PlusPlan) {
        _state.update { it.copy(selectedPlan = plan) }
    }

    fun subscribe() {
        val current = _state.value
        if (current.working) return
        val product = current.productFor(current.selectedPlan)
        if (!billingPort.isAvailable || product == null) {
            viewModelScope.launch { _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable")) }
            return
        }
        val userId = statusRepository.status.value?.user?.id
        if (userId.isNullOrBlank()) {
            viewModelScope.launch { _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable")) }
            return
        }

        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            // Double-snapshot free guard before checkout (matches iOS + mainsa):
            // subscription status may have changed since the sheet opened.
            val latest = (withContext(dispatchers.io) { subscriptionsRepository.me() } as? AppResult.Success)?.value
            if (latest == null) {
                _state.update { it.copy(working = false) }
                _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable"))
                return@launch
            }
            _state.update { it.copy(status = latest) }
            if (latest.plusActive) {
                withContext(dispatchers.io) { statusRepository.refresh() }
                appEvents.emit(AppEvent.PlusStatusChanged)
                _state.update { it.copy(working = false) }
                _effect.send(PremiumEffect.Activated)
                return@launch
            }
            if (!latest.appleAvailable || statusRepository.status.value?.user?.id != userId) {
                _state.update { it.copy(working = false) }
                _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable"))
                return@launch
            }

            when (billingPort.purchase(product.id, userId)) {
                PremiumBillingPurchaseResult.Success -> activateAfterStoreAction()
                PremiumBillingPurchaseResult.Cancelled,
                PremiumBillingPurchaseResult.Pending -> _state.update { it.copy(working = false) }
                PremiumBillingPurchaseResult.NotSupported -> {
                    _state.update { it.copy(working = false) }
                    _effect.send(PremiumEffect.ErrorKey("premium.errorUnavailable"))
                }
                is PremiumBillingPurchaseResult.Failed -> {
                    _state.update { it.copy(working = false) }
                    _effect.send(PremiumEffect.ErrorKey("premium.errorGeneric"))
                }
            }
        }
    }

    /** Restore purchases (required by Apple App Review Guideline 3.1.1). */
    fun restore() {
        if (_state.value.working || !billingPort.isAvailable) return
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            val restored = billingPort.restore()
            activateAfterStoreAction()
            if (!restored && !_state.value.isActive) {
                _effect.send(PremiumEffect.ErrorKey("premium.errorRestore"))
            }
        }
    }

    fun syncNow() {
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            billingPort.reconcilePendingEntitlements()
            val refreshed = (withContext(dispatchers.io) { subscriptionsRepository.me() } as? AppResult.Success)?.value
            if (refreshed != null) _state.update { it.copy(status = refreshed) }
            if (_state.value.isActive) {
                withContext(dispatchers.io) { statusRepository.refresh() }
                appEvents.emit(AppEvent.PlusStatusChanged)
                _state.update { it.copy(working = false) }
                _effect.send(PremiumEffect.Activated)
            } else {
                _state.update { it.copy(working = false) }
                _effect.send(PremiumEffect.ErrorKey("premium.errorSync"))
            }
        }
    }

    fun manage() {
        val current = _state.value
        val route = PremiumLogic.resolveManageRoute(current.status?.provider)
        viewModelScope.launch {
            if (route == ManageBillingRoute.StripePortal || !billingPort.isAvailable) {
                val portalResult = withContext(dispatchers.io) { subscriptionsRepository.portal() }
                when (portalResult) {
                    is AppResult.Success -> _effect.send(PremiumEffect.OpenUrl(portalResult.value))
                    is AppResult.Failure -> _effect.send(PremiumEffect.ErrorKey("premium.errorGeneric"))
                }
            } else {
                billingPort.showManageSubscriptions()
            }
        }
    }

    private suspend fun activateAfterStoreAction() {
        val firstCheck = (withContext(dispatchers.io) { subscriptionsRepository.me() } as? AppResult.Success)?.value
        if (firstCheck != null) _state.update { it.copy(status = firstCheck) }
        withContext(dispatchers.io) { statusRepository.refresh() }

        if (!_state.value.isActive) {
            billingPort.reconcilePendingEntitlements()
            val secondCheck = (withContext(dispatchers.io) { subscriptionsRepository.me() } as? AppResult.Success)?.value
            if (secondCheck != null) _state.update { it.copy(status = secondCheck) }
            if (_state.value.isActive) {
                withContext(dispatchers.io) { statusRepository.refresh() }
            }
        }

        _state.update { it.copy(working = false) }
        if (_state.value.isActive) {
            appEvents.emit(AppEvent.PlusStatusChanged)
            _effect.send(PremiumEffect.Activated)
        }
    }
}
