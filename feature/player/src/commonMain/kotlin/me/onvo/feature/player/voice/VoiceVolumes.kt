package me.onvo.feature.player.voice

import me.onvo.feature.player.session.MemoryPreferences
import me.onvo.feature.player.session.PlayPreferences

/**
 * How loud the player wants to hear certain people, kept on this device by account. The next room
 * gives everybody another seat, the account stays.
 */
class VoiceVolumes(
    private val preferences: PlayPreferences = MemoryPreferences(),
) {
    /** Who listens. People who share a phone do not share these choices. Null is a guest. */
    var owner: String? = null

    operator fun get(account: String): Double? = preferences[key(account)]?.toDoubleOrNull()

    operator fun set(
        account: String,
        volume: Double?,
    ) {
        preferences[key(account)] = volume?.toString()
    }

    private fun key(account: String) = "volume.${owner ?: "guest"}/$account"
}
