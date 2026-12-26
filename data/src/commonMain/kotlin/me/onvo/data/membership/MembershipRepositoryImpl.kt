package me.onvo.data.membership

import io.ktor.http.HttpMethod
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value
import me.onvo.data.account.LoginWork
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.JsonRow
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.MembershipLimits
import me.onvo.domain.membership.MembershipPlan
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.membership.WebPayment
import me.onvo.domain.session.SessionScopedCache

class MembershipRepositoryImpl(
    private val api: Api,
    scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
) : MembershipRepository,
    SessionScopedCache {
    private val memory = MutableStateFlow<LoadState<MembershipStatus>>(LoadState.Idle)
    override val status: StateFlow<LoadState<MembershipStatus>> = memory.asStateFlow()

    /** When the server itself answered last. Only touched in turns. */
    private var askedAt: Instant? = null

    private val work =
        LoginWork(scope) {
            memory.value = LoadState.Idle
            askedAt = null
        }

    override fun clearSession() = work.end()

    override suspend fun refresh(force: Boolean): AppResult<MembershipStatus, AppError> = work.turn {
        val known = memory.value.value
        if (known != null && !force && askedAt?.let { now() - it in 0.seconds..FRESH } == true) return@turn AppResult.success(known)
        if (known == null) {
            // Paints the plan of the last visit while the server thinks.
            val saved = api.cached(request) { it.membership() }
            memory.update { if (saved != null) LoadState.Loaded(saved) else it.begin() }
        }
        val result = api.fresh(request) { it.membership() }
        memory.update { it.finish(result) }
        if (result is AppResult.Success) askedAt = now()
        result
    }

    override suspend fun linkApplePurchase(signedTransaction: String): AppResult<MembershipStatus, AppError> = work.turn {
        val req =
            ApiRequest(
                method = HttpMethod.Post,
                path = "subscriptions/apple",
                body = buildJsonObject { put("signed_transaction", signedTransaction) },
            )
        val result = api.fresh(req) { it.membership() }
        if (result is AppResult.Success) {
            memory.value = LoadState.Loaded(result.value)
            askedAt = now()
        }
        result
    }

    override suspend fun linkGooglePurchase(purchaseToken: String): AppResult<MembershipStatus, AppError> = work.turn {
        val req =
            ApiRequest(
                method = HttpMethod.Post,
                path = "subscriptions/google",
                body = buildJsonObject { put("purchase_token", purchaseToken) },
            )
        val result = api.fresh(req) { it.membership() }
        if (result is AppResult.Success) {
            memory.value = LoadState.Loaded(result.value)
            askedAt = now()
        }
        result
    }

    private companion object {
        val FRESH = 60.seconds
        val request = ApiRequest.get("subscriptions/me", cached = true)
    }
}

internal fun JsonRow.membership(): MembershipStatus {
    val status =
        MembershipStatus(
            // Required on purpose: a broken answer must never turn a paying member into a free one.
            plusActive = flag("plus_active") ?: missing("plus_active"),
            plan = text("plan")?.let(::MembershipPlan),
            state = text("state"),
            source =
                text("provider")?.let {
                    when (it) {
                        "apple" -> BillingSource.AppStore
                        "google" -> BillingSource.GooglePlay
                        "stripe" -> BillingSource.Web
                        else -> BillingSource.Other
                    }
                },
            currentPeriodEnd = date("current_period_end"),
            payment =
                when (row("checkout")?.let { it.text("state") ?: "unknown" }) {
                    null, "open", "active", "ended" -> null
                    "due", "grace" -> WebPayment.Due
                    // A state this app does not know may be a payment on its way.
                    else -> WebPayment.Waiting
                },
            appleAvailable = flag("apple_available", or = false),
            applePlans = texts("apple_plans"),
            googleAvailable = flag("google_available", or = false),
            googlePlans = texts("google_plans"),
        )
    // Older servers do not send the numbers. The plan says what they would be.
    val usual = MembershipLimits.of(status.tier)
    return status.copy(
        limits = MembershipLimits(int("story_limit") ?: usual.stories, int("story_max_days") ?: usual.storyDays),
    )
}
