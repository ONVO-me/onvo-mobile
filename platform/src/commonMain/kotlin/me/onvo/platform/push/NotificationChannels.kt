package me.onvo.platform.push

/** The kinds of notifications as the system lists them. Sound and look of each belong to the system. */
interface NotificationChannels {
    /** @property isOn false when the person silenced this kind in the system settings. */
    data class Channel(
        val id: String,
        val name: String,
        val isOn: Boolean,
    )

    /** Empty before Android 8, and until the app made its channels. */
    fun all(): List<Channel>

    /** Opens the page of the system for one kind. False when there is none. */
    fun open(id: String): Boolean
}

expect fun createNotificationChannels(): NotificationChannels
