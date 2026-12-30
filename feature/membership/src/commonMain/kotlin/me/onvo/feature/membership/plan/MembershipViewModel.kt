package me.onvo.feature.membership.plan

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.design.badges.BadgeArtwork
import me.onvo.domain.account.PreferenceField
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.membership.GuestAccountResult
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipMath
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.MembershipTopic
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.billing.BillingPeriod
import me.onvo.platform.billing.BillingPlatform
import me.onvo.platform.billing.BillingProduct
import me.onvo.platform.billing.BillingPurchaseResult
import me.onvo.platform.billing.OnvoProductIds

/** Why the plans were opened. Without a [topic] somebody came to look at their plan. */
@Immutable
data class MembershipFocus(
    val tier: Membership? = null,
    val topic: MembershipTopic? = null,
) {
    val feature: PlanFeature? get() = PlanFeature.of(topic)
    val startsWithCreator: Boolean get() = tier == Membership.Creator || topic == MembershipTopic.Builder
}

/** The artwork next to a Creator's name. */
@Immutable
data class BadgeChoice(
    val chosen: BadgeArtwork = BadgeArtwork.Creator,
    val isLoaded: Boolean = false,
    val isSaving: Boolean = false,
)

@Immutable
data class MembershipState(
    val focus: MembershipFocus = MembershipFocus(),
    val stage: Stage = Stage.Loading,
    val me: Author? = null,
    /** The last known plan. It stays while the server can not be reached. */
    val status: MembershipStatus? = null,
    /** The last request for the plan did not get through, so [status] may be old. */
    val isStale: Boolean = false,
    val isRefreshing: Boolean = false,
    /** The plan whose benefits are listed for somebody without one. */
    val shown: Membership = if (focus.startsWithCreator) Membership.Creator else Membership.Plus,
    val badge: BadgeChoice = BadgeChoice(),
    /** A plan that has just started. */
    val welcome: Membership? = null,
    /** Store billing products (StoreKit 2 on iOS, Google Play Billing on Android). */
    val billingAvailable: Boolean = false,
    val billingPlatform: BillingPlatform = BillingPlatform.None,
    val storeProducts: ImmutableList<BillingProduct> = kotlinx.collections.immutable.persistentListOf(),
    val selectedPeriod: BillingPeriod = BillingPeriod.Annual,
    val isPurchasing: Boolean = false,
    val isRestoring: Boolean = false,
    /** Account opened by a guest purchase that still has no login of its own. */
    val needsLogin: Boolean = false,
    /** Notice shown on the guest Membership page (e.g. purchase belongs to another account or server unreachable). */
    val guestNotice: GuestNotice? = null,
) {
    enum class Stage { Loading, Failed, Guest, Ready }

    enum class GuestNotice { OtherAccount, Later }

    val tier: Membership? get() = status?.tier

    /** App Review Guideline 2.1: hide Creator tab when purchasing unless server lists Creator products. */
    val showsCreatorTab: Boolean
        get() {
            if (tier == Membership.Creator) return true
            if (!billingAvailable) return true
            val plans =
                when (billingPlatform) {
                    BillingPlatform.AppStore -> status?.applePlans.orEmpty()
                    BillingPlatform.GooglePlay -> status?.googlePlans.orEmpty()
                    BillingPlatform.None -> emptyList()
                }
            return plans.any { it.startsWith("creator_") }
        }

    val effectiveShown: Membership
        get() = if (shown == Membership.Creator && !showsCreatorTab) Membership.Plus else shown

    val features: ImmutableList<PlanFeature> get() = PlanFeature.of(tier ?: effectiveShown, focus.feature).toImmutableList()
}

sealed interface MembershipIntent {
    /** The page came to the front. */
    data object Appear : MembershipIntent

    data object Refresh : MembershipIntent

    data class Show(
        val tier: Membership,
    ) : MembershipIntent

    data class ChoosePeriod(
        val period: BillingPeriod,
    ) : MembershipIntent

    data object Subscribe : MembershipIntent

    data object Restore : MembershipIntent

    data object ManageSubscription : MembershipIntent

    data class ChooseBadge(
        val badge: BadgeArtwork,
    ) : MembershipIntent

    /** The greeting was read. */
    data object Greeted : MembershipIntent
}

sealed interface MembershipEffect {
    data class Success(
        val textKey: String,
    ) : MembershipEffect

    data class Problem(
        val textKey: String,
    ) : MembershipEffect
}

/**
 * The plan of this account and what the plans give. Nothing is sold here: an active plan shows up
 * with a refresh, whoever bills it.
 */
class MembershipViewModel(
    focus: MembershipFocus,
    private val membership: MembershipRepository,
    private val preferences: PreferencesRepository,
    private val session: SessionStore,
    private val billing: BillingManager? = null,
) : MviViewModel<MembershipState, MembershipIntent, MembershipEffect>(
    MembershipState(
        focus = focus,
        billingAvailable = billing?.isAvailable == true,
        billingPlatform = billing?.platform ?: BillingPlatform.None,
    ),
) {
    /** Whose plan the server confirmed last, and which one. */
    private var seen: Pair<String, Membership?>? = null

    init {
        viewModelScope.launch { session.state.collect(::settle) }
        viewModelScope.launch { membership.status.collect(::settle) }
        viewModelScope.launch { preferences.preferences.collect(::settle) }
        billing?.let { store ->
            viewModelScope.launch {
                store.products.collect { list ->
                    update { copy(storeProducts = list.toImmutableList()) }
                }
            }
            if (store.isAvailable) {
                viewModelScope.launch { runCatching { store.loadProducts() } }
            }
        }
        viewModelScope.launch {
            session.state
                .map { it.member?.id }
                .distinctUntilChanged()
                .collect { id ->
                    if (id != null) {
                        billing?.let { store ->
                            if (store.isAvailable) {
                                try {
                                    store.reconcilePendingEntitlements()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    // Best-effort entitlement reconciliation on sign-in.
                                }
                            }
                        }
                        load(force = false)
                    }
                }
        }
    }

    override fun onIntent(intent: MembershipIntent) {
        when (intent) {
            MembershipIntent.Appear -> {
                if (session.state.value.member != null) viewModelScope.launch { load(force = false) }
                if (billing?.isAvailable == true && state.value.storeProducts.isEmpty()) {
                    viewModelScope.launch { runCatching { billing.loadProducts() } }
                }
            }
            MembershipIntent.Refresh -> refresh()
            is MembershipIntent.Show -> update { copy(shown = intent.tier) }
            is MembershipIntent.ChoosePeriod -> update { copy(selectedPeriod = intent.period) }
            MembershipIntent.Subscribe -> subscribe()
            MembershipIntent.Restore -> restore()
            MembershipIntent.ManageSubscription -> {
                viewModelScope.launch { runCatching { billing?.showManageSubscriptions() } }
            }
            is MembershipIntent.ChooseBadge -> save(intent.badge)
            MembershipIntent.Greeted -> update { copy(welcome = null) }
        }
    }

    private fun subscribe() {
        val store = billing ?: return
        if (!store.isAvailable || state.value.isPurchasing) return
        val memberId = session.state.value.member?.id
        val isGuest = memberId == null
        val buyerToken = memberId ?: MembershipMath.guestToken()
        val productId =
            when (state.value.selectedPeriod) {
                BillingPeriod.Annual -> OnvoProductIds.ANNUAL
                BillingPeriod.Monthly -> OnvoProductIds.MONTHLY
            }
        update { copy(isPurchasing = true, guestNotice = null) }
        viewModelScope.launch {
            val result =
                try {
                    store.purchase(productId, buyerToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    BillingPurchaseResult.Failed(t.message ?: "Purchase failed")
                }
            update { copy(isPurchasing = false) }
            when (result) {
                is BillingPurchaseResult.Success -> {
                    if (isGuest && store.platform == BillingPlatform.AppStore) {
                        // `StoreKitBridge.verifyAndFinish` may have already opened the guest account
                        // via `jwsVerifier`; avoid double-calling `openGuestAccount` if already signed in.
                        if (session.state.value.member != null) {
                            session.refresh()
                            load(force = true)
                            update { copy(welcome = effectiveShown) }
                        } else {
                            when (membership.openGuestAccount(result.jwsRepresentation)) {
                                GuestAccountResult.Opened -> {
                                    session.refresh()
                                    load(force = true)
                                    update { copy(welcome = effectiveShown) }
                                }
                                GuestAccountResult.HasLogin -> {
                                    update { copy(guestNotice = MembershipState.GuestNotice.OtherAccount) }
                                }
                                GuestAccountResult.Later -> {
                                    update { copy(welcome = effectiveShown, guestNotice = MembershipState.GuestNotice.Later) }
                                }
                            }
                        }
                    } else {
                        load(force = true)
                        session.refresh()
                    }
                }
                BillingPurchaseResult.Pending -> send(MembershipEffect.Success("membership.payment.webWaiting"))
                BillingPurchaseResult.Cancelled -> Unit
                BillingPurchaseResult.NotSupported, is BillingPurchaseResult.Failed -> {
                    send(MembershipEffect.Problem("membership.error.purchase"))
                }
            }
        }
    }

    private fun restore() {
        val store = billing ?: return
        if (!store.isAvailable || state.value.isRestoring) return
        update { copy(isRestoring = true, guestNotice = null) }
        viewModelScope.launch {
            val restored =
                try {
                    store.restore()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
            if (session.state.value.member != null) {
                load(force = true)
                session.refresh()
            }
            update { copy(isRestoring = false) }
            if (restored) {
                send(MembershipEffect.Success("membership.restored"))
            } else {
                val key =
                    if (store.platform == BillingPlatform.GooglePlay) {
                        "membership.error.restoreNoneAndroid"
                    } else {
                        "membership.error.restoreNone"
                    }
                send(MembershipEffect.Problem(key))
            }
        }
    }

    private fun settle(state: SessionState) {
        val member = state.member
        val author = member?.author
        val needsLogin = member != null && !member.permissions.hasLogin
        // Another account starts from nothing.
        update {
            if (author?.id != me?.id) {
                copy(me = author, needsLogin = needsLogin, welcome = null, isStale = false, guestNotice = null)
            } else {
                copy(me = author, needsLogin = needsLogin)
            }
        }
        settle(membership.status.value)
    }

    private fun settle(plan: LoadState<MembershipStatus>) {
        val isMember = session.state.value.member != null
        val wasCreator = state.value.tier == Membership.Creator
        update { copy(status = if (isMember) plan.value else null, stage = stage(session.state.value, plan)) }
        if (!wasCreator && state.value.tier == Membership.Creator) viewModelScope.launch { preferences.loadPreferences() }
    }

    private fun settle(all: PreferencesState) = update {
        copy(
            badge =
                BadgeChoice(
                    chosen = BadgeArtwork.of(all.shown?.creatorBadge) ?: BadgeArtwork.Creator,
                    isLoaded = all.shown != null,
                    isSaving = PreferenceField.CreatorBadge in all.saving,
                ),
        )
    }

    private fun stage(
        session: SessionState,
        plan: LoadState<MembershipStatus>,
    ): MembershipState.Stage = when {
        session is SessionState.Launching -> MembershipState.Stage.Loading
        session.member == null -> MembershipState.Stage.Guest
        plan.value != null -> MembershipState.Stage.Ready
        plan.error != null -> MembershipState.Stage.Failed
        else -> MembershipState.Stage.Loading
    }

    private suspend fun load(force: Boolean): AppError? {
        val member = session.state.value.member ?: return null
        val wasFree =
            seen?.takeIf { it.first == member.id }?.let { it.second == null }
                // Without a network at the start only the ID is known, and that says nothing about a plan.
                ?: (member.author.username.isNotEmpty() && !member.permissions.isPlus)
        val answer = membership.refresh(force)
        if (session.state.value.member
                ?.id != member.id
        ) {
            return null
        }
        update { copy(isStale = answer is AppResult.Failure) }
        if (answer is AppResult.Failure) return answer.error
        val tier = (answer as AppResult.Success).value.tier
        seen = member.id to tier
        if (wasFree && tier != null) {
            update { copy(welcome = tier) }
            // The locks of the other screens follow the session.
            session.refresh()
        }
        return null
    }

    private fun refresh() {
        if (state.value.isRefreshing || session.state.value.member == null) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            val before = state.value.status
            val error = load(force = true)
            if (error == null && state.value.welcome == null) session.refresh()
            update { copy(isRefreshing = false) }
            when {
                error == null ->
                    if (state.value.welcome == null && before != null) {
                        send(MembershipEffect.Success("membership.android.upToDate"))
                    }
                // Without any plan on screen the page itself says so.
                before == null -> Unit
                error.isOffline -> send(MembershipEffect.Problem("membership.android.offline"))
                else -> send(MembershipEffect.Problem("membership.error.load"))
            }
        }
    }

    private fun save(badge: BadgeArtwork) {
        val now = state.value.badge
        if (!now.isLoaded || now.isSaving || badge == now.chosen) return
        viewModelScope.launch {
            when (val answer = preferences.setCreatorBadge(badge.wireName)) {
                // Everything that shows this person asks the session for the badge.
                is AppResult.Success -> session.refresh()
                is AppResult.Failure -> {
                    send(MembershipEffect.Problem("badge.picker.error"))
                    // The plan may have ended in the meantime.
                    if (answer.error.isForbidden) load(force = true)
                }
            }
        }
    }
}
