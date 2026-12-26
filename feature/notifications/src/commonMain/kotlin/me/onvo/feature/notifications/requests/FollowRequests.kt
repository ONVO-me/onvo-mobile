package me.onvo.feature.notifications.requests

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState
import me.onvo.core.result.AppResult
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.feature.notifications.LateChanges

/** Somebody who asked to follow. An approved person stays in place, to be followed back. */
data class RequestRow(
    val person: Author,
    val isApproved: Boolean = false,
)

data class RequestsState(
    val rows: ImmutableList<RequestRow> = persistentListOf(),
    val list: PagedState<Author> = PagedState(),
    /** All who wait, also the ones that are not loaded. */
    val total: Int = 0,
)

internal enum class RequestOutcome {
    Done,

    /** They took the request back before it was approved. */
    Gone,
    Failed,
}

/** The people who ask to follow, for the list of notifications and for their own page. */
internal class FollowRequests(
    private val follows: FollowsRepository,
    private val live: LiveUpdates,
    private val badges: AccountBadges,
    private val late: LateChanges,
    private val scope: CoroutineScope,
) {
    private data class Approved(
        val person: Author,
        val index: Int,
    )

    private val list = PagedList(scope, follows.requests()) { it.id }
    private val approved = MutableStateFlow<List<Approved>>(emptyList())

    val state: Flow<RequestsState> =
        combine(list.state, approved, late.hidden, badges.counts) { page, approved, hidden, counts ->
            val waiting = page.items.filter { person -> key(person) !in hidden && approved.none { it.person.id == person.id } }
            val rows = waiting.mapTo(mutableListOf()) { RequestRow(it) }
            for (row in approved) rows.add(row.index.coerceAtMost(rows.size), RequestRow(row.person, isApproved = true))
            RequestsState(rows.toImmutableList(), page, if (page.hasMore) maxOf(waiting.size, counts.followRequests) else waiting.size)
        }.distinctUntilChanged()

    /** Follows the server until the scope ends. */
    fun start() {
        list.load()
        scope.launch { live.changes(AccountTopics.FollowRequests).collect { if (!list.state.value.isFirstLoad) list.refresh() } }
    }

    /** Asks again, and lets go of the people who were approved. */
    fun refresh() = list.refresh().also { approved.value = emptyList() }

    fun load() = list.load()

    fun loadMore() = list.loadMore()

    fun loadMore(after: Author) = list.loadMore(after)

    suspend fun approve(person: Author): RequestOutcome {
        val index = list.items.filter { key(it) !in late.hidden.value }.indexOfFirst { it.id == person.id }
        if (index < 0) return RequestOutcome.Done
        approved.update { it + Approved(person, index) }
        count(-1)
        var isGone = false
        val answer =
            list.remove(person.id) {
                follows.accept(person.id).also { isGone = it is AppResult.Success && !it.value }
            }
        val isDone = answer is AppResult.Success
        if (!isDone || isGone) approved.update { rows -> rows.filterNot { it.person.id == person.id } }
        if (!isDone) count(+1)
        return when {
            !isDone -> RequestOutcome.Failed
            isGone -> RequestOutcome.Gone
            else -> RequestOutcome.Done
        }
    }

    /** The server hears of it when the time to take it back is over. [onFailed] runs if it refuses. */
    fun decline(
        person: Author,
        onFailed: () -> Unit,
    ) {
        count(-1)
        late.make(key(person)) {
            if (follows.decline(person.id) is AppResult.Success) {
                list.remove(person.id)
            } else {
                count(+1)
                onFailed()
            }
        }
    }

    fun undo(person: Author): Boolean = late.undo(key(person)).also { if (it) count(+1) }

    private fun count(change: Int) = badges.followRequestsAre((badges.counts.value.followRequests + change).coerceAtLeast(0))

    private fun key(person: Author) = "request:${person.id}"
}
