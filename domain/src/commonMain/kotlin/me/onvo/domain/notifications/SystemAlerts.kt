package me.onvo.domain.notifications

/**
 * What this app has in the notification list of the system.
 *
 * Screens say what somebody has read, so that alerts about it leave the list. A chat needs no
 * call, see ChatPresence. What was read on another device leaves by itself.
 */
interface SystemAlerts {
    fun questionRead(id: String)

    /** The list of notifications is on screen, which shows everything that is not a message. */
    fun activitySeen()
}
