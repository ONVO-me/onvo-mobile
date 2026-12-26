package me.onvo.domain.search

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author

/**
 * What the search page needs besides the games, which `GameQuery.text` finds. The server has no
 * search for posts.
 */
interface SearchRepository {
    /** Best match first. An empty query finds nobody without asking. */
    suspend fun people(query: String): AppResult<ImmutableList<Author>, AppError>

    /** The last people that were opened from the search, on this device and for this session. */
    val recentPeople: StateFlow<ImmutableList<Author>>

    fun opened(person: Author)

    fun forget(personId: String)

    fun clearRecent()

    companion object {
        const val MAX_RECENT = 10
    }
}
