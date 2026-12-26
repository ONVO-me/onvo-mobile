package me.onvo.domain.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow

/** The last words this person searched games with. They stay on the device and end with the login. */
interface GameSearchHistory {
    /** Newest first. */
    val words: StateFlow<ImmutableList<String>>

    /** Puts the words at the top. Upper and lower case do not make a difference. */
    fun remember(text: String)

    fun forget(word: String)

    fun clear()

    companion object {
        const val MOST = 8
    }
}
