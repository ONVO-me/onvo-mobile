package me.onvo.platform.billing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import me.onvo.platform.providePlatformInfo

class BillingContractTest {
    @Test
    fun productIdsUseExactAppStoreCase() {
        assertEquals("me.onvo.ONVO.Monthly", OnvoProductIds.MONTHLY)
        assertEquals("me.onvo.ONVO.Annual", OnvoProductIds.ANNUAL)
        assertEquals(listOf("me.onvo.ONVO.Monthly", "me.onvo.ONVO.Annual"), OnvoProductIds.ALL)
    }

    @Test
    fun platformBillingAvailabilityMatchesPlatform() = runTest {
        val manager = BillingManagerFactory().create()
        if (providePlatformInfo().name == "iOS") {
            assertTrue(manager.isAvailable)
        } else {
            assertFalse(manager.isAvailable)
            assertEquals(BillingPurchaseResult.NotSupported, manager.purchase(OnvoProductIds.ANNUAL, "42"))
            assertFalse(manager.restore())
        }
    }
}
