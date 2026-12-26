package me.onvo.feature.rooms.parts

import com.russhwolf.settings.Settings

/** Small choices about rooms that stay on this device, whoever is signed in. */
class RoomChoices(
    private val settings: Settings,
) {
    /** The directory shows rows instead of large covers. */
    var showsRows: Boolean
        get() = settings.getBoolean(ROWS, false)
        set(value) = settings.putBoolean(ROWS, value)

    /** The form of a new room offered once to show the room on the profile. */
    var wasPresenceOffered: Boolean
        get() = settings.getBoolean(PRESENCE, false)
        set(value) = settings.putBoolean(PRESENCE, value)

    private companion object {
        const val ROWS = "rooms.showsRows"
        const val PRESENCE = "rooms.presenceOffered"
    }
}
