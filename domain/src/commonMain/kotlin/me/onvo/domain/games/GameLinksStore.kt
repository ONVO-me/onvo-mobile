package me.onvo.domain.games

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value

/** Snapshot of the signed-in member's personal game links and unread response counts. */
@Immutable
data class GameLinksState(
    val links: LoadState<ImmutableList<PersonalLink>> = LoadState.Idle,
    val next: Int? = null,
    val isLoadingMore: Boolean = false,
    val samples: ImmutableList<Game> = persistentListOf(),
    val seen: Map<String, Int> = emptyMap(),
) {
    /** Responses that came in since the owner last opened the results of [link]. */
    fun newCount(link: PersonalLink): Int = (link.count - (seen[link.id] ?: link.count)).coerceAtLeast(0)

    /** Total unseen responses across all loaded personal links. */
    val totalNew: Int
        get() = links.value.orEmpty().sumOf(::newCount)
}

/**
 * Shared store of the signed-in member's personal game links, powering both the Link tab badge
 * and the "Game links" page.
 */
interface GameLinksStore {
    val state: StateFlow<GameLinksState>

    /** Loads the first page (and interactive sample games when empty). */
    suspend fun load()

    /** Silently refreshes the first page without flashing a loading state (for tab badges). */
    suspend fun refreshQuietly()

    /** Appends the next page if [GameLinksState.next] is present. */
    suspend fun loadMore()

    /** Marks the current response count of [link] as seen. */
    fun sawResults(link: PersonalLink)

    /** Optimistically pauses or resumes [link], reverting on server failure. */
    suspend fun setPaused(
        paused: Boolean,
        link: PersonalLink,
    ): EmptyResult<AppError>

    /** Optimistically removes [link], reverting on server failure. */
    suspend fun delete(link: PersonalLink): EmptyResult<AppError>
}
