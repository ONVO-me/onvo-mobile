package me.onvo.feature.player.host

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.feature.player.session.GraphicsOption
import me.onvo.feature.player.session.PlayPreferences
import me.onvo.feature.player.session.PlaySettings
import me.onvo.feature.player.session.PlaySettingsStore
import me.onvo.play.contract.GraphicsValue

class GamePerformanceProfileTest {
    private val gb = 1024L * 1024L * 1024L

    @Test
    fun lowRamDeviceGetsConstrainedWebGlBudget() {
        val profile = GamePerformanceProfile.resolve(isLowRam = true, totalRamBytes = 3 * gb, sdkInt = 33, density = 3.0f)
        assertEquals(1.0f, profile.maxPixelRatio)
        assertEquals(0.75f, profile.maxWebGlPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
        assertEquals(1, profile.maxWebGlAnisotropy)
        assertEquals(512, profile.maxWebGlTextureSize)
        assertTrue(profile.preferLowGraphics)
        assertEquals(GraphicsValue.Choice("low"), profile.defaultGraphics["resolution"])
        assertEquals(GraphicsValue.Choice("off"), profile.defaultGraphics["reflections"])
        assertEquals(GraphicsValue.Flag(false), profile.defaultGraphics["rain"])
    }

    @Test
    fun sixGbAndroidTenKirinDeviceGetsConstrainedWebGlBudget() {
        // Matches HUAWEI AQM-LX1 (Kirin 710 / Mali-G51, 5.82 GB RAM, Android 10 API 29, 3.0x density)
        val profile =
            GamePerformanceProfile.resolve(
                isLowRam = false,
                totalRamBytes = 5_960_000_000L,
                sdkInt = 29,
                density = 3.0f,
                hardware = "kirin710",
            )
        assertEquals(1.0f, profile.maxPixelRatio)
        assertEquals(0.75f, profile.maxWebGlPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
        assertEquals(1, profile.maxWebGlAnisotropy)
        assertEquals(512, profile.maxWebGlTextureSize)
        assertTrue(profile.preferLowGraphics)
    }

    @Test
    fun modernConstrainedSocEvenWithEightGbRamGetsConstrainedWebGlBudget() {
        val profile =
            GamePerformanceProfile.resolve(
                isLowRam = false,
                totalRamBytes = 8 * gb,
                sdkInt = 33,
                density = 3.0f,
                hardware = "mt6768",
            )
        assertEquals(0.75f, profile.maxWebGlPixelRatio)
        assertEquals(1, profile.maxWebGlAnisotropy)
        assertEquals(512, profile.maxWebGlTextureSize)
        assertTrue(profile.preferLowGraphics)
    }

    @Test
    fun sixGbAndroidTwelveMidRangeDeviceGetsBalancedBudget() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 6 * gb, sdkInt = 31, density = 3.0f)
        assertEquals(1.25f, profile.maxPixelRatio)
        assertEquals(1.0f, profile.maxWebGlPixelRatio)
        assertTrue(profile.disableWebGlAntialias)
        assertEquals(2, profile.maxWebGlAnisotropy)
        assertEquals(1024, profile.maxWebGlTextureSize)
        assertFalse(profile.preferLowGraphics)
    }

    @Test
    fun upperMidModernDeviceCapsAtOnePointFiveWithAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 8 * gb, sdkInt = 34, density = 3.0f)
        assertEquals(1.5f, profile.maxPixelRatio)
        assertEquals(1.5f, profile.maxWebGlPixelRatio)
        assertFalse(profile.disableWebGlAntialias)
        assertEquals(4, profile.maxWebGlAnisotropy)
        assertEquals(2048, profile.maxWebGlTextureSize)
        assertFalse(profile.preferLowGraphics)
    }

    @Test
    fun flagshipDeviceCapsAtTwoPointZeroWithAa() {
        val profile = GamePerformanceProfile.resolve(isLowRam = false, totalRamBytes = 12 * gb, sdkInt = 35, density = 3.5f)
        assertEquals(2.0f, profile.maxPixelRatio)
        assertEquals(2.0f, profile.maxWebGlPixelRatio)
        assertFalse(profile.disableWebGlAntialias)
        assertEquals(8, profile.maxWebGlAnisotropy)
        assertEquals(0, profile.maxWebGlTextureSize)
        assertFalse(profile.preferLowGraphics)
    }

    @Test
    fun settingsStoreAppliesLowGraphicsDefaultsUnlessPlayerOverrodeThem() {
        val backing = mutableMapOf<String, String>()
        val prefs =
            object : PlayPreferences {
                override fun get(key: String): String? = backing[key]

                override fun set(
                    key: String,
                    value: String,
                ) {
                    backing[key] = value
                }
            }
        val defaults =
            mapOf(
                "resolution" to GraphicsValue.Choice("low"),
                "reflections" to GraphicsValue.Choice("off"),
                "rain" to GraphicsValue.Flag(false),
            )
        val store = PlaySettingsStore(prefs, defaults)
        val initial = store.load("hara-42-cairo")
        assertEquals(GraphicsValue.Choice("low"), GraphicsOption.Resolution.value(initial))
        assertEquals(GraphicsValue.Choice("off"), GraphicsOption.Reflections.value(initial))
        assertEquals(GraphicsValue.Flag(false), GraphicsOption.Rain.value(initial))

        // Explicit player choice overrides the device default.
        store.save(PlaySettings(graphics = mapOf("resolution" to GraphicsValue.Choice("high"))), "hara-42-cairo")
        val updated = store.load("hara-42-cairo")
        assertEquals(GraphicsValue.Choice("high"), GraphicsOption.Resolution.value(updated))
        assertEquals(GraphicsValue.Choice("off"), GraphicsOption.Reflections.value(updated))
    }
}
