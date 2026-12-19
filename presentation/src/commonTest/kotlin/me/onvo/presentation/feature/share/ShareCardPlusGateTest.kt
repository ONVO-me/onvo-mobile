package me.onvo.presentation.feature.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class ShareCardPlusGateTest {
    @Test
    fun clientPolicyAllowsFreeTemplatesWithoutPlus() = runTest {
        val policy = ClientOnlyShareCardExportPolicy()
        assertEquals(
            ShareCardGateResult.Allowed,
            policy.authorizeExport("noir", isPremium = false, clientPlusActive = false),
        )
    }

    @Test
    fun clientPolicyBlocksPremiumTemplatesWithoutPlus() = runTest {
        val policy = ClientOnlyShareCardExportPolicy()
        assertEquals(
            ShareCardGateResult.RequiresPlus,
            policy.authorizeExport("aurora", isPremium = true, clientPlusActive = false),
        )
    }

    @Test
    fun clientPolicyAllowsPremiumTemplatesWithPlus() = runTest {
        val policy = ClientOnlyShareCardExportPolicy()
        assertEquals(
            ShareCardGateResult.Allowed,
            policy.authorizeExport("aurora", isPremium = true, clientPlusActive = true),
        )
    }

    @Test
    fun serverHookSkipsNetworkForFreeOrClientLockedTemplates() = runTest {
        var calls = 0
        val policy = ServerHookShareCardExportPolicy {
            calls++
            true
        }

        assertEquals(
            ShareCardGateResult.Allowed,
            policy.authorizeExport("mono", isPremium = false, clientPlusActive = false),
        )
        assertEquals(
            ShareCardGateResult.RequiresPlus,
            policy.authorizeExport("retro", isPremium = true, clientPlusActive = false),
        )
        assertEquals(0, calls)
    }

    @Test
    fun serverHookEnforcesServerDenialEvenWhenClientReportsPlus() = runTest {
        var lastTemplate: String? = null
        val policy = ServerHookShareCardExportPolicy { id ->
            lastTemplate = id
            false
        }

        assertEquals(
            ShareCardGateResult.RequiresPlus,
            policy.authorizeExport("bubble", isPremium = true, clientPlusActive = true),
        )
        assertEquals("bubble", lastTemplate)
    }
}
