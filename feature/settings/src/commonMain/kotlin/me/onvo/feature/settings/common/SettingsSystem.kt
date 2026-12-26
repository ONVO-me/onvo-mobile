package me.onvo.feature.settings.common

import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import org.koin.core.module.Module

/** What the pages of the settings need from this device. */
interface SettingsSystem {
    val app: AppVersion

    /** Opens a mail app with a letter to [address]. False when there is none. */
    fun writeMail(
        address: String,
        subject: String? = null,
        body: String? = null,
    ): Boolean

    /** The page of the system where the size of all text is chosen. False when there is none. */
    fun openTextSize(): Boolean

    /** Whether the clock of this device counts to 24. */
    fun is24Hour(): Boolean

    /** How far the clock of this device is east of UTC, right now. */
    fun utcOffsetMinutes(): Int = TimeZone.currentSystemDefault().offsetAt(Clock.System.now()).totalSeconds / 60
}

data class AppVersion(
    val name: String,
    val build: String,
    /** "Android 16 (Pixel 9)", for a mail to the support. */
    val device: String,
)

/** [SettingsSystem] of this platform. */
internal expect val settingsSystemModule: Module
