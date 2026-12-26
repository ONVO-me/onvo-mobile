package me.onvo.domain.membership

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MembershipTest {
    private val end = Instant.parse("2027-12-24T21:41:25Z")

    @Test
    fun theTierNeedsAnActivePlan() {
        assertNull(MembershipStatus(plusActive = false, plan = MembershipPlan.CreatorAnnual).tier)
        assertEquals(Membership.Plus, MembershipStatus(plusActive = true).tier)
        assertEquals(Membership.Plus, MembershipStatus(plusActive = true, plan = MembershipPlan("team_weekly")).tier)
        assertEquals(Membership.Creator, MembershipStatus(plusActive = true, plan = MembershipPlan.CreatorMonthly).tier)
    }

    @Test
    fun onlyACertainRenewalIsPromised() {
        val web = MembershipStatus(plusActive = true, state = "active", source = BillingSource.Web, currentPeriodEnd = end)
        assertEquals(PlanEnd.Renews(end), web.end)
        assertEquals(PlanEnd.Until(end), web.copy(state = "canceled").end)
        assertEquals(PlanEnd.Until(end), web.copy(source = BillingSource.AppStore).end)
        assertNull(web.copy(plusActive = false).end)
    }

    @Test
    fun closingAnAccountWarnsAboutARunningPlan() {
        val store = MembershipStatus(plusActive = true, state = "active", source = BillingSource.AppStore)
        assertEquals(BillingSource.AppStore, store.closingWarning)
        assertNull(store.copy(state = "canceled").closingWarning)
        assertNull(store.copy(source = BillingSource.Other).closingWarning)
        assertNull(store.copy(plusActive = false).closingWarning)
    }

    @Test
    fun creatorIncludesPlus() {
        assertTrue(PlanBenefit.entries.all { it.isIn(Membership.Creator) })
        assertFalse(PlanBenefit.Badge.isIn(Membership.Plus))
        assertFalse(PlanBenefit.Rooms.isIn(null))
        assertEquals(PlanBenefit.entries.size, Membership.entries.sumOf { PlanBenefit.addedBy(it).size })
    }
}
