package me.onvo.domain.build

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow

/**
 * Read-only view of the signed-in member's MindWire build chats, exposed across feature modules
 * (e.g. "Edit with AI" on Game pages and Project pages) without coupling to `:feature:studio`.
 */
interface BuildSessionsLookup {
    val sessions: StateFlow<ImmutableList<BuildSession>>

    suspend fun load(again: Boolean = false)

    fun chatForGame(gameId: String): BuildSession? = sessions.value.firstOrNull { it.game == gameId }
}
