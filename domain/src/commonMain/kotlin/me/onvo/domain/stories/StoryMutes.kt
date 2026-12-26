package me.onvo.domain.stories

import kotlinx.coroutines.flow.StateFlow

/**
 * People whose stories the viewer does not want to be shown. They stay in the row, at its end, and
 * nothing plays by itself. The server knows no such list, so it stays on this device, one for each
 * account.
 */
interface StoryMutes {
    /** Account IDs. */
    val people: StateFlow<Set<String>>

    fun set(
        userId: String,
        isMuted: Boolean,
    )
}
