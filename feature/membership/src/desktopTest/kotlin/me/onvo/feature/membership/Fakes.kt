package me.onvo.feature.membership

import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.finish
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.MembershipLimits
import me.onvo.domain.membership.MembershipPlan
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

val end: Instant = Instant.fromEpochSeconds(1_800_000_000)
val sam = Author("7", "sam", "Sam Rivers", bio = "I draw small worlds.")
val free = MembershipStatus(plusActive = false)
val plus =
    MembershipStatus(
        plusActive = true,
        plan = MembershipPlan.PlusAnnual,
        state = "active",
        source = BillingSource.Web,
        currentPeriodEnd = end,
        limits = MembershipLimits(20, 3),
    )
val creator = plus.copy(plan = MembershipPlan.CreatorMonthly, source = BillingSource.AppStore)

fun failure(status: Int): AppResult.Failure<AppError> = AppResult.Failure(
    if (status == 0) AppError.Network.NoConnection() else AppError.Network.ClientError(status),
)

class FakeMembership(
    start: MembershipStatus? = null,
    var answer: AppResult<MembershipStatus, AppError> = AppResult.Success(free),
) : MembershipRepository {
    override val status = MutableStateFlow<LoadState<MembershipStatus>>(if (start == null) LoadState.Idle else LoadState.Loaded(start))
    val asked = mutableListOf<Boolean>()

    override suspend fun refresh(force: Boolean): AppResult<MembershipStatus, AppError> {
        asked += force
        val now = answer
        status.value = status.value.finish(now)
        return now
    }
}

class FakeSession(
    start: SessionState = member(),
) : SessionStore {
    override val state = MutableStateFlow(start)
    override val ended = MutableStateFlow<LoginEnding?>(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow<ServerNotice?>(null)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)
    var refreshes = 0

    override fun lookAround() = Unit

    override fun acknowledgeEnding() = Unit

    override fun dismissNotice(id: String) = Unit

    override suspend fun refresh(): EmptyResult<AppError> {
        refreshes += 1
        return AppResult.Success(Unit)
    }

    override suspend fun checkRegion(): EmptyResult<AppError> = AppResult.Success(Unit)

    companion object {
        fun member(
            author: Author = sam,
            isPlus: Boolean = false,
        ) = SessionState.Member(author, MemberPermissions(isPlus))
    }
}

class FakePreferences(
    var saved: AccountPreferences? = AccountPreferences(),
) : PreferencesRepository {
    override val preferences = MutableStateFlow(PreferencesState())
    var answer: EmptyResult<AppError> = AppResult.Success(Unit)
    val cards = mutableListOf<LinkCardStyle?>()
    val badges = mutableListOf<String>()

    override suspend fun loadPreferences(force: Boolean): EmptyResult<AppError> {
        preferences.value = PreferencesState(saved, error = if (saved == null) AppError.Network.NoConnection() else null)
        return AppResult.Success(Unit)
    }

    override suspend fun setLinkCard(card: LinkCardStyle?): EmptyResult<AppError> {
        cards += card
        if (answer is AppResult.Success) saved = saved?.copy(card = card)
        preferences.value = PreferencesState(saved)
        return answer
    }

    override suspend fun setCreatorBadge(badge: String): EmptyResult<AppError> {
        badges += badge
        if (answer is AppResult.Success) saved = saved?.copy(creatorBadge = badge)
        preferences.value = PreferencesState(saved)
        return answer
    }

    override suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ) = answer

    override suspend fun setCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ) = answer

    override suspend fun setPrivate(isPrivate: Boolean) = answer

    override suspend fun setLanguage(language: String) = Unit

    override val schedules = MutableStateFlow<LoadState<List<DailySchedule>>>(LoadState.Idle)

    override suspend fun loadSchedules() = answer

    override suspend fun addSchedule(
        kind: DailySchedule.Kind,
        hours: ClockHours,
    ): AppResult<DailySchedule, AppError> = failure(404)

    override suspend fun removeSchedule(id: String) = answer

    override val blockedAccounts = MutableStateFlow<LoadState<List<BlockedAccount>>>(LoadState.Idle)

    override suspend fun loadBlockedAccounts() = answer

    override suspend fun unblock(id: String) = answer

    override val blockedWords = MutableStateFlow<LoadState<List<String>>>(LoadState.Idle)

    override suspend fun loadBlockedWords() = answer

    override suspend fun setBlockedWords(words: List<String>) = answer
}
