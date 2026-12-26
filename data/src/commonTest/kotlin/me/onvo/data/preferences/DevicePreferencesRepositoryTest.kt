package me.onvo.data.preferences

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.data.settings.KvStore
import me.onvo.domain.settings.Autoplay
import me.onvo.domain.settings.DevicePreferences

class DevicePreferencesRepositoryTest {
    @Test
    fun choicesSurviveARestart() {
        val store = KvStore(MapSettings())
        assertEquals(DevicePreferences(), DevicePreferencesRepositoryImpl(store).preferences.value)
        val chosen = DevicePreferences(reduceTransparency = true, haptics = false, autoplay = Autoplay.Wifi, dataSaver = true)
        DevicePreferencesRepositoryImpl(store).update { chosen }
        assertEquals(chosen, DevicePreferencesRepositoryImpl(store).preferences.value)
    }

    @Test
    fun anUnknownSavedChoiceFallsBack() {
        val store = KvStore(MapSettings())
        store.putString("media.autoplay", "Sometimes")
        assertEquals(Autoplay.Always, DevicePreferencesRepositoryImpl(store).preferences.value.autoplay)
    }

    @Test
    fun videosFollowTheNetwork() {
        assertTrue(DevicePreferences().mayAutoplay(isMetered = true))
        assertFalse(DevicePreferences(autoplay = Autoplay.Wifi).mayAutoplay(isMetered = true))
        assertTrue(DevicePreferences(autoplay = Autoplay.Wifi).mayAutoplay(isMetered = false))
        assertFalse(DevicePreferences(autoplay = Autoplay.Never).mayAutoplay(isMetered = false))
        assertFalse(DevicePreferences(dataSaver = true).mayAutoplay(isMetered = true))
        assertTrue(DevicePreferences(dataSaver = true).mayAutoplay(isMetered = false))
    }
}
