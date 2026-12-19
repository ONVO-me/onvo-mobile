package me.onvo.presentation.feature.premium

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PremiumLogicTest {
    @Test
    fun screenStateUsesServerAsSoleSourceOfTruth() {
        assertEquals(
            PremiumScreenState.Active,
            PremiumLogic.resolveScreenState(serverPlusActive = true, storeEntitled = false),
        )
        assertEquals(
            PremiumScreenState.Active,
            PremiumLogic.resolveScreenState(serverPlusActive = true, storeEntitled = true),
        )
        assertEquals(
            PremiumScreenState.Syncing,
            PremiumLogic.resolveScreenState(serverPlusActive = false, storeEntitled = true),
        )
        assertEquals(
            PremiumScreenState.Buy,
            PremiumLogic.resolveScreenState(serverPlusActive = false, storeEntitled = false),
        )
    }

    @Test
    fun manageRouteDispatchesStripeToPortalAndOthersToPlatformStore() {
        assertEquals(ManageBillingRoute.StripePortal, PremiumLogic.resolveManageRoute("stripe"))
        assertEquals(ManageBillingRoute.StripePortal, PremiumLogic.resolveManageRoute("STRIPE"))
        assertEquals(ManageBillingRoute.PlatformStore, PremiumLogic.resolveManageRoute("apple"))
        assertEquals(ManageBillingRoute.PlatformStore, PremiumLogic.resolveManageRoute(null))
    }

    @Test
    fun annualMonthlyEquivalentPreservesCurrencyFormatting() {
        assertEquals("$5.00/mo", PremiumLogic.annualMonthlyEquivalent("$59.99", "/mo"))
        assertEquals("SAR 18.33/mo", PremiumLogic.annualMonthlyEquivalent("SAR 219.99", "/mo"))
        assertEquals("5,00 €/mo", PremiumLogic.annualMonthlyEquivalent("59,99 €", "/mo"))
        assertNull(PremiumLogic.annualMonthlyEquivalent(null, "/mo"))
        assertNull(PremiumLogic.annualMonthlyEquivalent("Free", "/mo"))
    }
}
