package me.onvo.domain.settings

import kotlinx.coroutines.flow.StateFlow

/** Choices about how the app feels. They stay on this device and belong to no account. */
data class DevicePreferences(
    /** Bars and floating buttons become solid. */
    val reduceTransparency: Boolean = false,
    val haptics: Boolean = true,
    val autoplay: Autoplay = Autoplay.Always,
    /** Smaller pictures, and nothing is loaded ahead on mobile data. */
    val dataSaver: Boolean = false,
) {
    /** Whether a video may start by itself on this network. */
    fun mayAutoplay(isMetered: Boolean): Boolean = when (autoplay) {
        Autoplay.Always -> !(dataSaver && isMetered)
        Autoplay.Wifi -> !isMetered
        Autoplay.Never -> false
    }

    /** Whether something may be loaded before anybody asked for it. */
    fun mayPreload(isMetered: Boolean): Boolean = !(dataSaver && isMetered)
}

/** When videos start without a tap. */
enum class Autoplay { Always, Wifi, Never }

interface DevicePreferencesRepository {
    val preferences: StateFlow<DevicePreferences>

    fun update(change: (DevicePreferences) -> DevicePreferences)
}
