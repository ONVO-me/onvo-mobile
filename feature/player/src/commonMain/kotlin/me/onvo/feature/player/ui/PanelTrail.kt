package me.onvo.feature.player.ui

import me.onvo.feature.player.session.PlayerPanel

/** The way back from a page that opened on top of another one, inside the same sheet. */
object PanelTrail {
    /**
     * @param current where the page before led back to.
     * @return null when the page was opened from the game itself.
     */
    fun back(
        from: PlayerPanel?,
        to: PlayerPanel?,
        current: PlayerPanel?,
    ): PlayerPanel? {
        if (to == null || to.isTab) return null
        return if (from == null || from.isTab) from else current
    }
}

/** Room, chat and settings share a header and lead to everything else. */
val PlayerPanel.isTab: Boolean
    get() = this == PlayerPanel.Room || this == PlayerPanel.Chat || this == PlayerPanel.Settings
