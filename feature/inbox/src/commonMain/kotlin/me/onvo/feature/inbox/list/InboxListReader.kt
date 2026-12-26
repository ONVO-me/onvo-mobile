package me.onvo.feature.inbox.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.isOffline
import me.onvo.domain.chats.Inbox
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.chats.InboxPlace
import me.onvo.domain.chats.InboxRows
import me.onvo.domain.chats.OutboxState

/**
 * Reads one [InboxPlace] for a screen: when it appears, when something changed on the server, when
 * the reader pulls or comes to the end. The inbox and its shelves share it.
 */
class InboxListReader(
    private val scope: CoroutineScope,
    private val inbox: Inbox,
    /** The place on screen now. */
    private val place: () -> InboxPlace,
) {
    data class Activity(
        val isLoadingMore: Boolean = false,
        /** Somebody pulled the list down. */
        val isRefreshing: Boolean = false,
        /** Counts what came to an end, so that the end of the list asks again. */
        val round: Int = 0,
    )

    private val running = MutableStateFlow(Activity())
    val activity: StateFlow<Activity> = running.asStateFlow()

    private var visit: Job? = null
    private var more: Job? = null

    fun setVisible(isVisible: Boolean) {
        visit?.cancel()
        visit =
            if (!isVisible) {
                null
            } else {
                val shown = place()
                scope.launch {
                    launch { inbox.show(shown) }
                    inbox.follow(shown)
                }
            }
    }

    /** Another place came on screen. */
    fun changed() {
        more?.cancel()
        more = null
        running.update { it.copy(isLoadingMore = false) }
        if (visit != null) setVisible(true)
    }

    fun refresh() {
        if (running.value.isRefreshing) return
        running.update { it.copy(isRefreshing = true) }
        scope.launch {
            inbox.refresh(place())
            running.update { it.copy(isRefreshing = false) }
        }
    }

    fun retry() {
        scope.launch { inbox.retry(place()) }
    }

    fun loadMore() {
        if (more?.isActive == true) return
        running.update { it.copy(isLoadingMore = true) }
        more =
            scope.launch {
                inbox.loadMore(place())
                running.update { it.copy(isLoadingMore = false, round = it.round + 1) }
            }
    }

    /** Everything around [shown], which the caller may have filtered or held still. */
    fun state(
        all: InboxRows,
        shown: ImmutableList<InboxRowState>,
        activity: Activity,
    ) = InboxListState(
        phase =
            when {
                shown.isNotEmpty() -> InboxListState.Phase.Ready
                all.isFirstLoad -> InboxListState.Phase.Loading
                all.error != null -> InboxListState.Phase.Failed
                // Nothing to show yet, but there are older rows behind.
                all.canLoadMore -> InboxListState.Phase.Loading
                else -> InboxListState.Phase.Empty
            },
        rows = shown,
        hasProblem = all.error != null,
        isOffline = all.error?.isOffline == true,
        hasMore = all.canLoadMore,
        isLoadingMore = activity.isLoadingMore,
        isRefreshing = activity.isRefreshing,
        end = activity.round to all.entries.size,
    )
}

internal fun List<InboxEntry>.rows(
    outbox: OutboxState,
    me: String?,
): ImmutableList<InboxRowState> = map { InboxRowState.of(it, outbox, me) }.toImmutableList()
