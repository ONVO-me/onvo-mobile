package me.onvo.feature.membership

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.text.Strings
import me.onvo.design.badges.BadgeArtwork
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.membership.Membership
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionState
import me.onvo.feature.membership.plan.MembershipEffect
import me.onvo.feature.membership.plan.MembershipFocus
import me.onvo.feature.membership.plan.MembershipIntent
import me.onvo.feature.membership.plan.MembershipState.Stage
import me.onvo.feature.membership.plan.MembershipViewModel
import me.onvo.feature.membership.plan.PlanFeature
import me.onvo.feature.membership.plan.PlanTable
import me.onvo.navigation.MembershipTopic

@OptIn(ExperimentalCoroutinesApi::class)
class MembershipViewModelTest {
    @BeforeTest
    fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private val session = FakeSession()
    private val membership = FakeMembership()
    private val preferences = FakePreferences()

    private fun model(focus: MembershipFocus = MembershipFocus()) = MembershipViewModel(focus, membership, preferences, session)

    @Test
    fun `a free member sees the plans and no greeting`() = runTest {
        val state = model().state.value
        assertEquals(Stage.Ready, state.stage)
        assertNull(state.tier)
        assertNull(state.welcome)
        assertEquals(Membership.Plus, state.shown)
        assertEquals(listOf(false), membership.asked)
    }

    @Test
    fun `a guest is never asked for a plan`() = runTest {
        session.state.value = SessionState.Guest
        val model = model()
        model.onIntent(MembershipIntent.Appear)
        model.onIntent(MembershipIntent.Refresh)
        assertEquals(Stage.Guest, model.state.value.stage)
        assertTrue(membership.asked.isEmpty())
    }

    @Test
    fun `what led here decides the plan and the first benefit`() {
        assertEquals(
            PlanFeature.Senders,
            model(MembershipFocus(topic = MembershipTopic.Messages))
                .state.value.features
                .first(),
        )
        assertEquals(
            PlanFeature.Rooms,
            model(MembershipFocus(topic = MembershipTopic.Voice))
                .state.value.features
                .first(),
        )
        assertEquals(
            PlanFeature.Badge,
            model()
                .state.value.features
                .first(),
        )
        val builder = model(MembershipFocus(topic = MembershipTopic.Builder)).state.value
        assertEquals(Membership.Creator, builder.shown)
        assertEquals(listOf(PlanFeature.CreatorBadge, PlanFeature.Everything), builder.features)
        for (topic in MembershipTopic.entries) {
            val features = model(MembershipFocus(topic = topic)).state.value.features
            assertEquals(features.size, features.toSet().size)
        }
    }

    @Test
    fun `a plan that starts during a refresh is greeted once and opens the locks`() = runTest {
        val model = model()
        membership.answer = AppResult.Success(plus)
        model.onIntent(MembershipIntent.Refresh)
        assertEquals(Membership.Plus, model.state.value.welcome)
        assertEquals(1, session.refreshes)
        model.onIntent(MembershipIntent.Greeted)
        model.onIntent(MembershipIntent.Refresh)
        assertNull(model.state.value.welcome)
        assertEquals(MembershipEffect.Success("membership.android.upToDate"), model.effects.first())
    }

    @Test
    fun `a plan taken elsewhere is greeted when the page opens`() {
        membership.status.value = LoadState.Loaded(free)
        membership.answer = AppResult.Success(plus)
        assertEquals(Membership.Plus, model().state.value.welcome)
    }

    @Test
    fun `an old member is not greeted`() {
        session.state.value = FakeSession.member(isPlus = true)
        membership.answer = AppResult.Success(plus)
        assertNull(model().state.value.welcome)
    }

    @Test
    fun `a start without a network says nothing about the plan`() {
        session.state.value = FakeSession.member(Author("7", ""))
        membership.answer = AppResult.Success(plus)
        assertNull(model().state.value.welcome)
    }

    @Test
    fun `another account that already has a plan is not greeted`() {
        val model = model()
        membership.answer = AppResult.Success(plus)
        session.state.value = FakeSession.member(Author("8", "kim"), isPlus = true)
        assertEquals(
            "kim",
            model.state.value.me
                ?.username,
        )
        assertEquals(Membership.Plus, model.state.value.tier)
        assertNull(model.state.value.welcome)
    }

    @Test
    fun `the last plan stays without a network`() = runTest {
        session.state.value = FakeSession.member(isPlus = true)
        membership.status.value = LoadState.Loaded(plus)
        membership.answer = failure(0)
        val model = model()
        assertEquals(Membership.Plus, model.state.value.tier)
        assertTrue(model.state.value.isStale)
        model.onIntent(MembershipIntent.Refresh)
        assertEquals(MembershipEffect.Problem("membership.android.offline"), model.effects.first())
        assertFalse(model.state.value.isRefreshing)
        membership.answer = AppResult.Success(plus)
        model.onIntent(MembershipIntent.Appear)
        assertFalse(model.state.value.isStale)
    }

    @Test
    fun `without any answer the page offers to try again`() {
        membership.answer = failure(500)
        val model = model()
        assertEquals(Stage.Failed, model.state.value.stage)
        membership.answer = AppResult.Success(free)
        model.onIntent(MembershipIntent.Refresh)
        assertEquals(Stage.Ready, model.state.value.stage)
    }

    @Test
    fun `a creator chooses a badge`() = runTest {
        session.state.value = FakeSession.member(isPlus = true)
        membership.answer = AppResult.Success(creator)
        preferences.saved = AccountPreferences(creatorBadge = "crown")
        val model = model()
        assertEquals(BadgeArtwork.Crown, model.state.value.badge.chosen)
        model.onIntent(MembershipIntent.ChooseBadge(BadgeArtwork.Crown))
        assertTrue(preferences.badges.isEmpty())
        model.onIntent(MembershipIntent.ChooseBadge(BadgeArtwork.Play))
        assertEquals(listOf("play"), preferences.badges)
        assertEquals(BadgeArtwork.Play, model.state.value.badge.chosen)
        assertEquals(1, session.refreshes)
    }

    @Test
    fun `a refused badge goes back and looks at the plan again`() = runTest {
        session.state.value = FakeSession.member(isPlus = true)
        membership.answer = AppResult.Success(creator)
        val model = model()
        preferences.answer = failure(403)
        membership.answer = AppResult.Success(free)
        model.onIntent(MembershipIntent.ChooseBadge(BadgeArtwork.Arcade))
        assertEquals(BadgeArtwork.Creator, model.state.value.badge.chosen)
        assertEquals(MembershipEffect.Problem("badge.picker.error"), model.effects.first())
        assertNull(model.state.value.tier)
    }

    @Test
    fun `no text of the page names a shop or a price`() {
        val keys =
            PlanFeature.entries.flatMap { listOfNotNull(it.titleKey, it.detailKey) } + PlanTable.rows.map { it.titleKey } +
                listOf(
                    "membership.android.elsewhere",
                    "membership.android.refresh",
                    "membership.android.purposeCreator",
                    "membership.locked.hint",
                    "membership.gate.open",
                    "membership.storage.plus",
                )
        for (language in listOf("en", "ar")) {
            for (key in keys) {
                val text = Strings.text(key, language, emptyMap())
                assertTrue(text != key && text.isNotBlank(), key)
                assertFalse(Regex("App Store|Stripe|iPhone|Google Play|[$€£]|onvo\\.me").containsMatchIn(text), "$key: $text")
            }
        }
    }
}
