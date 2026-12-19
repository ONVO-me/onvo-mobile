package me.onvo.presentation.feature.premium

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.events.DefaultAppEvents
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.PlusStatus
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StatusUser
import me.onvo.domain.repository.SubscriptionsRepository

@OptIn(ExperimentalCoroutinesApi::class)
class PremiumViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = PremiumTestDispatchers(testDispatcher)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun annualPreselectedAndPurchaseActivatesPlus() = runTest(testDispatcher) {
        var active = false
        val subsRepo =
            FakeSubscriptionsRepository(
                onMe = {
                    AppResult.success(PlusStatus(plusActive = active, appleAvailable = true))
                },
            )
        val billing =
            FakeBillingPort(
                isAvailable = true,
                initialProducts =
                    listOf(
                        PremiumBillingProduct(
                            id = PlusPlan.Annual.productId,
                            displayName = "Annual",
                            description = "Yearly",
                            displayPrice = "$59.99",
                            plan = PlusPlan.Annual,
                        ),
                    ),
                onPurchase = { _, _ ->
                    active = true
                    PremiumBillingPurchaseResult.Success
                },
            )
        val vm = PremiumViewModel(subsRepo, FakePremiumStatusRepository(), billing, DefaultAppEvents(), dispatchers)
        try {
            assertEquals(PlusPlan.Annual, vm.state.value.selectedPlan)
            vm.load()
            advanceUntilIdle()
            assertEquals(PremiumScreenState.Buy, vm.state.value.screenState)
            assertTrue(vm.state.value.canSubscribe)

            vm.subscribe()
            advanceUntilIdle()
            assertEquals(PremiumScreenState.Active, vm.state.value.screenState)
            assertEquals(PremiumEffect.Activated, vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun syncingStateReconcilesAndStripeManageOpensPortalUrl() = runTest(testDispatcher) {
        var active = false
        val subsRepo =
            FakeSubscriptionsRepository(
                onMe = {
                    AppResult.success(
                        PlusStatus(
                            plusActive = active,
                            appleAvailable = true,
                            provider = if (active) "stripe" else null,
                        ),
                    )
                },
                onPortal = { AppResult.success("https://billing.stripe.com/session/123") },
            )
        val billing =
            FakeBillingPort(
                isAvailable = true,
                initialEntitled = true,
                onReconcile = { active = true },
            )
        val vm = PremiumViewModel(subsRepo, FakePremiumStatusRepository(), billing, DefaultAppEvents(), dispatchers)
        try {
            assertEquals(PremiumScreenState.Syncing, vm.state.value.screenState)
            vm.syncNow()
            advanceUntilIdle()
            assertEquals(PremiumScreenState.Active, vm.state.value.screenState)
            assertEquals(PremiumEffect.Activated, vm.effect.first())

            vm.manage()
            advanceUntilIdle()
            assertEquals(PremiumEffect.OpenUrl("https://billing.stripe.com/session/123"), vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun restoreWithoutActiveSubscriptionShowsRestoreErrorAndAndroidFallsBackToStatusOnly() = runTest(testDispatcher) {
        val subsRepo =
            FakeSubscriptionsRepository(
                onMe = { AppResult.success(PlusStatus(plusActive = false, appleAvailable = true)) },
            )
        val iosBilling = FakeBillingPort(isAvailable = true, onRestore = { false })
        val vm = PremiumViewModel(subsRepo, FakePremiumStatusRepository(), iosBilling, DefaultAppEvents(), dispatchers)
        try {
            vm.load()
            advanceUntilIdle()
            vm.restore()
            advanceUntilIdle()
            assertEquals(PremiumEffect.ErrorKey("premium.errorRestore"), vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }

        val androidBilling = FakeBillingPort(isAvailable = false)
        val androidVm = PremiumViewModel(subsRepo, FakePremiumStatusRepository(), androidBilling, DefaultAppEvents(), dispatchers)
        try {
            androidVm.load()
            advanceUntilIdle()
            assertFalse(androidVm.state.value.storeAvailable)
            assertFalse(androidVm.state.value.canSubscribe)
        } finally {
            androidVm.viewModelScope.cancel()
        }
    }
}

private class PremiumTestDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val unconfined: CoroutineDispatcher = dispatcher
}

private class FakeSubscriptionsRepository(
    private val onMe: suspend () -> AppResult<PlusStatus, AppError>,
    private val onPortal: suspend () -> AppResult<String, AppError> = { AppResult.failure(AppError.Network.NoConnection()) },
) : SubscriptionsRepository {
    override suspend fun me(): AppResult<PlusStatus, AppError> = onMe()

    override suspend fun portal(): AppResult<String, AppError> = onPortal()

    override suspend fun linkAppleTransaction(signedTransaction: String): AppResult<PlusStatus, AppError> = onMe()
}

private class FakePremiumStatusRepository : StatusRepository {
    private val _status = MutableStateFlow<AppStatus?>(AppStatus(user = StatusUser(id = "77", username = "nora")))
    override val status: StateFlow<AppStatus?> = _status

    override suspend fun refresh(): AppResult<AppStatus, AppError> = AppResult.success(_status.value!!)

    override fun markNotificationsSeen() = Unit

    override fun markInboxAnswered() = Unit

    override fun updateRequestCount(n: Int) = Unit

    override suspend fun markWebviewSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun markDialogSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = AppResult.success(Unit)

    override fun clear() {
        _status.value = null
    }
}

private class FakeBillingPort(
    override val isAvailable: Boolean,
    initialProducts: List<PremiumBillingProduct> = emptyList(),
    initialEntitled: Boolean = false,
    private val onPurchase: suspend (String, String?) -> PremiumBillingPurchaseResult = { _, _ -> PremiumBillingPurchaseResult.Cancelled },
    private val onRestore: suspend () -> Boolean = { false },
    private val onReconcile: suspend () -> Unit = {},
) : PremiumBillingPort {
    override val products = MutableStateFlow(initialProducts)
    override val entitled = MutableStateFlow(initialEntitled)
    override val loadFailed = MutableStateFlow(false)
    var manageShown: Boolean = false

    override suspend fun loadProducts() = Unit

    override suspend fun purchase(
        productId: String,
        userId: String?,
    ): PremiumBillingPurchaseResult = onPurchase(productId, userId)

    override suspend fun restore(): Boolean = onRestore()

    override suspend fun showManageSubscriptions() {
        manageShown = true
    }

    override suspend fun reconcilePendingEntitlements() = onReconcile()
}
