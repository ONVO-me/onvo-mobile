package me.onvo.data.membership

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.data.account.FakeServer
import me.onvo.data.account.data
import me.onvo.data.account.failed
import me.onvo.data.account.fixture
import me.onvo.data.account.lost
import me.onvo.data.account.ok
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipLimits
import me.onvo.domain.membership.PlanBenefit
import me.onvo.domain.membership.PlanEnd
import me.onvo.domain.membership.WebPayment
import me.onvo.domain.membership.has
import me.onvo.domain.membership.limits
import me.onvo.domain.membership.tier
import me.onvo.domain.session.SessionGeneration

@OptIn(ExperimentalCoroutinesApi::class)
class MembershipRepositoryTest {
    private val route = "GET subscriptions/me"

    private fun TestScope.plans(server: FakeServer) = MembershipRepositoryImpl(server.api, backgroundScope, server.now)

    @Test
    fun recordedPlansAreRead() = runTest {
        val server = FakeServer(this).apply { on(route, fixture("subscriptions/plus")) }
        val plans = plans(server)
        assertNull(plans.tier)
        val plus = plans.refresh().ok()
        assertEquals(Membership.Plus, plans.tier)
        assertEquals(BillingSource.Other, plus.source)
        assertIs<PlanEnd.Until>(plus.end)
        assertFalse(plus.googleAvailable)
        assertEquals(MembershipLimits.of(Membership.Plus), plus.limits, "this server did not send them")
        assertTrue(plans.has(PlanBenefit.Stories))
        assertFalse(plans.has(PlanBenefit.Badge))
        server.on(route, fixture("subscriptions/creator"))
        plans.refresh().ok()
        assertEquals(Membership.Creator, plans.tier)
        server.on(route, fixture("subscriptions/free"))
        plans.refresh().ok()
        assertNull(plans.tier)
        assertEquals(MembershipLimits(), plans.limits)
    }

    @Test
    fun theServerKnowsTheLimitsAndThePayment() = runTest {
        val server = FakeServer(this)
        val plans = plans(server)

        fun answer(checkout: String) = data(
            """{"plus_active":true,"story_limit":20,"story_max_days":3,"plan":"plus_monthly","state":"active","provider":"stripe",""" +
                """"current_period_end":"2027-01-01T00:00:00Z","checkout":$checkout}""",
        )
        server.on(route, answer("null"))
        val status = plans.refresh().ok()
        assertEquals(MembershipLimits(20, 3), status.limits)
        assertIs<PlanEnd.Renews>(status.end)
        assertNull(status.payment)
        for ((state, payment) in mapOf(
            "open" to null,
            "ended" to null,
            "grace" to WebPayment.Due,
            "due" to WebPayment.Due,
            "pending" to WebPayment.Waiting,
        )) {
            server.on(route, answer("""{"state":"$state"}"""))
            assertEquals(payment, plans.refresh().ok().payment, state)
        }
    }

    @Test
    fun aBrokenAnswerDoesNotTakeAPlanAway() = runTest {
        val server = FakeServer(this).apply { on(route, fixture("subscriptions/plus")) }
        val plans = plans(server)
        plans.refresh().ok()
        server.on(route, data("{}"))
        assertIs<AppError.Network.Serialization>(plans.refresh().failed())
        assertEquals(Membership.Plus, plans.tier)
        server.on(route, lost)
        plans.refresh().failed()
        assertEquals(Membership.Plus, plans.tier)
    }

    @Test
    fun anAnswerOfTheLastMinuteIsEnough() = runTest {
        val server = FakeServer(this).apply { on(route, fixture("subscriptions/plus")) }
        val plans = plans(server)
        plans.refresh(force = false).ok()
        plans.refresh(force = false).ok()
        assertEquals(1, server.calls.size)
        advanceTimeBy(61_000)
        plans.refresh(force = false).ok()
        plans.refresh().ok()
        assertEquals(3, server.calls.size)
    }

    @Test
    fun thePlanIsKnownWithoutAConnectionAndNotToTheNextAccount() = runTest {
        val folder = Path(Files.createTempDirectory("onvo-plan").toString())
        val server = FakeServer(this, folder).apply { on(route, fixture("subscriptions/plus")) }
        plans(server).refresh().ok()
        advanceUntilIdle()
        server.on(route, lost)
        val later = plans(server)
        later.refresh()
        assertEquals(Membership.Plus, later.tier)
        val question = async { later.refresh() }
        runCurrent()
        SessionGeneration.advance()
        assertIs<AppError.Auth.SessionExpired>(question.await().failed())
        runCurrent()
        assertEquals(LoadState.Idle, later.status.value)
    }
}
