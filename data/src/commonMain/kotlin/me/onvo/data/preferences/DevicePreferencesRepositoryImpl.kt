package me.onvo.data.preferences

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import me.onvo.data.settings.KvStore
import me.onvo.domain.settings.Autoplay
import me.onvo.domain.settings.DevicePreferences
import me.onvo.domain.settings.DevicePreferencesRepository

class DevicePreferencesRepositoryImpl(
    private val store: KvStore,
) : DevicePreferencesRepository {
    private val current = MutableStateFlow(read())
    override val preferences: StateFlow<DevicePreferences> = current.asStateFlow()

    override fun update(change: (DevicePreferences) -> DevicePreferences) {
        val next = current.updateAndGet(change)
        store.putBoolean(TRANSPARENCY, next.reduceTransparency)
        store.putBoolean(HAPTICS, next.haptics)
        store.putString(AUTOPLAY, next.autoplay.name)
        store.putBoolean(DATA_SAVER, next.dataSaver)
    }

    private fun read(): DevicePreferences {
        val default = DevicePreferences()
        return DevicePreferences(
            reduceTransparency = store.getBoolean(TRANSPARENCY, default.reduceTransparency),
            haptics = store.getBoolean(HAPTICS, default.haptics),
            autoplay = Autoplay.entries.firstOrNull { it.name == store.getString(AUTOPLAY) } ?: default.autoplay,
            dataSaver = store.getBoolean(DATA_SAVER, default.dataSaver),
        )
    }

    private companion object {
        const val TRANSPARENCY = "look.reduceTransparency"
        const val HAPTICS = "look.haptics"
        const val AUTOPLAY = "media.autoplay"
        const val DATA_SAVER = "media.dataSaver"
    }
}
