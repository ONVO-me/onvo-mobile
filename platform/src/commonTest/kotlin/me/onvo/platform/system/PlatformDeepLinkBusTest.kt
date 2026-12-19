package me.onvo.platform.system

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlatformDeepLinkBusTest {
    @Test
    fun buffersColdStartUrlAndConsumesOnce() {
        // Drain any prior test value
        PlatformDeepLinkBus.consumePending()

        PlatformDeepLinkBus.onIncomingUrl("  onvo://post/123  ")
        assertEquals("onvo://post/123", PlatformDeepLinkBus.consumePending())
        assertNull(PlatformDeepLinkBus.consumePending())
    }

    @Test
    fun ignoresBlankUrls() {
        PlatformDeepLinkBus.consumePending()
        PlatformDeepLinkBus.onIncomingUrl("   ")
        assertNull(PlatformDeepLinkBus.consumePending())
    }
}
