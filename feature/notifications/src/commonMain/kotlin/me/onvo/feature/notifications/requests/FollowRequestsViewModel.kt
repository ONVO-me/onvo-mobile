package me.onvo.feature.notifications.requests

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.feature.notifications.AlertMessage
import me.onvo.mvi.MviViewModel

sealed interface FollowRequestsIntent {
    data class Approve(
        val person: Author,
    ) : FollowRequestsIntent

    data class Decline(
        val person: Author,
    ) : FollowRequestsIntent

    data class Undo(
        val person: Author,
    ) : FollowRequestsIntent

    data class Seen(
        val person: Author,
    ) : FollowRequestsIntent

    data object Refresh : FollowRequestsIntent

    data object Retry : FollowRequestsIntent

    data object LoadMore : FollowRequestsIntent
}

data class FollowRequestsState(
    val requests: RequestsState = RequestsState(),
    /** Somebody pulled the list. */
    val isRefreshing: Boolean = false,
)

internal class FollowRequestsViewModel(
    session: SessionStore,
    requestsOf: (CoroutineScope) -> FollowRequests,
) : MviViewModel<FollowRequestsState, FollowRequestsIntent, AlertMessage>(FollowRequestsState()) {
    private val requests = requestsOf(viewModelScope)

    init {
        viewModelScope.launch { requests.state.collect { update { copy(requests = it) } } }
        if (session.isMember) requests.start()
    }

    override fun onIntent(intent: FollowRequestsIntent) {
        when (intent) {
            is FollowRequestsIntent.Approve ->
                viewModelScope.launch { requests.approve(intent.person).message(intent.person)?.let(::send) }
            is FollowRequestsIntent.Decline -> {
                requests.decline(intent.person) { send(AlertMessage.Failed) }
                send(AlertMessage.Declined(intent.person))
            }
            is FollowRequestsIntent.Undo -> if (!requests.undo(intent.person)) send(AlertMessage.TooLate)
            is FollowRequestsIntent.Seen -> requests.loadMore(intent.person)
            FollowRequestsIntent.Refresh -> refresh()
            FollowRequestsIntent.Retry -> requests.load()
            FollowRequestsIntent.LoadMore -> requests.loadMore()
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            update { copy(isRefreshing = true) }
            requests.refresh().join()
            update { copy(isRefreshing = false) }
        }
    }
}

internal fun RequestOutcome.message(person: Author): AlertMessage? = when (this) {
    RequestOutcome.Done -> AlertMessage.Approved(person)
    RequestOutcome.Gone -> AlertMessage.RequestGone
    RequestOutcome.Failed -> AlertMessage.Failed
}
