package me.onvo.domain.chats

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.joinAll
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.questions.QuestionShelf
import me.onvo.domain.questions.QuestionsRepository

/** One place of the inbox, ready to draw. */
data class InboxRows(
    val entries: ImmutableList<InboxEntry> = persistentListOf(),
    /** Nothing is known yet: the place for skeletons. */
    val isFirstLoad: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = false,
    /** Part of the list did not load. See [Inbox.retry]. */
    val error: AppError? = null,
) {
    /** Everything was read and there is nothing. */
    val isEmpty: Boolean get() = entries.isEmpty() && !isFirstLoad && !canLoadMore && error == null
}

/**
 * Chats, groups and questions as one list. Every row comes from the shared lists of the
 * repositories, so a question that was archived is gone everywhere.
 *
 *     val inbox = Inbox(chats, questions, live)
 *     val rows = inbox.rows(place)
 *     inbox.show(place)      // when it comes on screen
 *     inbox.follow(place)    // while it is there
 *
 * Make one for each login. Everything is meant for the main thread.
 */
class Inbox(
    private val chats: ChatsRepository,
    private val questions: QuestionsRepository,
    private val live: LiveUpdates,
) {
    /** One paged list and how its rows look here. */
    private class Source<T>(
        val list: PagedList<T>,
        val topic: AccountTopics,
        val isShown: (T) -> Boolean = { true },
        val entry: (T) -> InboxEntry,
    ) {
        fun slice(state: PagedState<T>) = InboxSlice(
            entries = state.items.filter(isShown).map(entry),
            health =
                when (state.phase) {
                    PagedPhase.Idle, PagedPhase.Loading -> InboxSlice.Health.Waiting
                    PagedPhase.Loaded -> if (state.moreError == null) InboxSlice.Health.Ready else InboxSlice.Health.Failed
                    is PagedPhase.Failed -> InboxSlice.Health.Failed
                },
            hasMore = state.hasMore,
            oldest = state.items.lastOrNull()?.let { entry(it).date },
        )

        val slice: InboxSlice get() = slice(list.state.value)

        fun retry(): Job? = with(list.state.value) {
            when {
                moreError != null -> list.loadMore()
                phase is PagedPhase.Failed || refreshError != null -> list.refresh()
                else -> null
            }
        }
    }

    private fun sources(place: InboxPlace): List<Source<*>> = when (place) {
        is InboxPlace.Folder ->
            listOf(
                Source(questions.list(place.shelf), AccountTopics.Questions) {
                    when (place.shelf) {
                        QuestionShelf.Sent -> InboxEntry.Sent(it)
                        QuestionShelf.Answered -> InboxEntry.Answered(it)
                        else -> InboxEntry.Received(it)
                    }
                },
            )

        is InboxPlace.Filtered ->
            when (place.filter) {
                InboxFilter.All -> listOf(direct(), groups(), received())
                InboxFilter.Requests -> listOf(Source(chats.requests, AccountTopics.DirectMessages) { InboxEntry.Direct(it) })
                InboxFilter.Chats -> listOf(direct(), groups())
                InboxFilter.Groups -> listOf(groups())
                InboxFilter.Anonymous -> listOf(received(onlyAnonymous = true))
                InboxFilter.Games ->
                    listOf(
                        Source(chats.directGames, AccountTopics.DirectMessages) { InboxEntry.Direct(it, isShare = true) },
                        Source(chats.groupGames, AccountTopics.Groups) { InboxEntry.Group(it, isShare = true) },
                    )
            }
    }

    private fun direct() = Source(chats.direct, AccountTopics.DirectMessages) { InboxEntry.Direct(it) }

    private fun groups() = Source(chats.groups, AccountTopics.Groups) { InboxEntry.Group(it) }

    private fun received(onlyAnonymous: Boolean = false) =
        Source(questions.received, AccountTopics.Questions, { !onlyAnonymous || it.isAnonymous }) { InboxEntry.Received(it) }

    // Rows

    fun rows(place: InboxPlace): Flow<InboxRows> {
        val sources = sources(place)
        return combine(sources.map { it.list.state }) { rowsOf(sources) }.distinctUntilChanged()
    }

    private fun rowsOf(sources: List<Source<*>>): InboxRows {
        val slices = sources.map { it.slice }
        val states = sources.map { it.list.state.value }
        val entries = InboxMerger.rows(slices).toImmutableList()
        return InboxRows(
            entries = entries,
            isFirstLoad = entries.isEmpty() && states.any { it.isFirstLoad },
            isRefreshing = states.any { it.isRefreshing },
            isLoadingMore = states.any { it.isLoadingMore },
            canLoadMore = slices.any { it.canGrow },
            error = states.firstNotNullOfOrNull { it.error ?: it.refreshError ?: it.moreError },
        )
    }

    // Loading

    /** Call when a place comes on screen. Rows that are there stay while newer ones load. */
    suspend fun show(place: InboxPlace) =
        sources(place).map { if (it.list.state.value.isFirstLoad) it.list.load() else it.list.refresh() }.joinAll()

    suspend fun refresh(place: InboxPlace) = sources(place).map { it.list.refresh() }.joinAll()

    /** Reads again what changed on the server, until it is cancelled. Other places read when they appear. */
    suspend fun follow(place: InboxPlace) {
        val sources = sources(place)
        val topics = sources.fold(AccountTopics(0)) { all, source -> all + source.topic }
        live.changes(topics).collect { changed -> sources.filter { it.topic in changed }.map { it.list.refresh() }.joinAll() }
    }

    /**
     * Loads further back until new rows show up. A chip that shows few of the loaded rows may need
     * several pages, but never more than three at once.
     */
    suspend fun loadMore(place: InboxPlace) {
        val sources = sources(place)
        val before = rowsOf(sources).entries.size
        repeat(MAX_ROUNDS) {
            val behind = InboxMerger.lagging(sources.map { it.slice })
            if (behind.isEmpty()) return
            behind.map { sources[it].list.loadMore() }.joinAll()
            if (rowsOf(sources).entries.size >= maxOf(before + 1, SCREENFUL)) return
        }
    }

    /** Tries again what did not load, and leaves the rest alone. */
    suspend fun retry(place: InboxPlace) = sources(place).mapNotNull { it.retry() }.joinAll()

    private companion object {
        const val MAX_ROUNDS = 3
        const val SCREENFUL = 15
    }
}
