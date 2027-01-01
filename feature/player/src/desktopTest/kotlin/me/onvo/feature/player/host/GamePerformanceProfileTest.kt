package me.onvo.feature.player.host

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GamePerformanceProfileTest {
    private val gb = 1024L * 1024L * 1024L

    @Test
    fun lowRamDeviceCapsDprToOneAndDisablesAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = true, totalRamBytes = 3 * gb, sdkInt = 33, density = 3.0f)
        assertEquals(1.0f, profile.maxPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
    }

    @Test
    fun fourGbAndroidTenDeviceCapsDprToOneAndDisablesAa() {
        // Matches HUAWEI AQM-LX1 (Kirin 710, 4 GB RAM, Android 10 API 29, 3.0x density)
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 4 * gb, sdkInt = 29, density = 3.0f)
        assertEquals(1.0f, profile.maxPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
    }

    @Test
    fun sixGbMidRangeDeviceCapsDprToOnePointTwoFiveAndDisablesAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 6 * gb, sdkInt = 30, density = 3.0f)
        assertEquals(1.25f, profile.maxPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
    }

    @Test
    fun upperMidModernDeviceCapsAtOnePointFiveWithAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 8 * gb, sdkInt = 34, density = 3.0f)
        assertEquals(1.5f, profile.maxPixelRatio)
        assertFalse(profile.disableWebGlAntialias)
    }

    @Test
    fun flagshipDeviceCapsAtTwoPointZeroWithAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 12 * gb, sdkInt = 35, density = 3.5f)
        assertEquals(2.0f, profile.maxPixelRatio)
        assertFalse(profile.disableWebGlAntialias)
    }
}
