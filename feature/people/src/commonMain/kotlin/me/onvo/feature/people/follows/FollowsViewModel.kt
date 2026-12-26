package me.onvo.feature.people.follows

import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.isForbidden
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel

/** Who follows somebody, and whom they follow. */
class FollowsViewModel(
    private val username: String,
    side: FollowsSide,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    private val session: SessionStore,
) : MviViewModel<FollowsState, FollowsIntent, FollowsEffect>(
        FollowsState(username, side, isMember = session.state.value.member != null),
    ) {
    private class Lists(
        val followers: PagedList<Author>,
        val following: PagedList<Author>,
    )

    private var lists: Lists? = null
    private var loading: Job? = null

    init {
        viewModelScope.launch {
            session.state.map { it.member?.id }.distinctUntilChanged().collectLatest { me ->
                update { copy(isMember = me != null, isOwn = isOwn(people.peek(username), me)) }
                if (me != null) appear()
            }
        }
        viewModelScope.launch { people.observe(username).filterNotNull().collect(::show) }
        viewModelScope.launch {
            follows.relationships
                .map { it.removedFollowers }
                .distinctUntilChanged()
                .collect { update { copy(removed = it) } }
        }
    }

    override fun onIntent(intent: FollowsIntent) {
        when (intent) {
            FollowsIntent.Appear -> appear()
            is FollowsIntent.Show -> {
                update { copy(side = intent.side) }
                list(intent.side)?.load()
            }
            is FollowsIntent.Seen -> list(intent.side)?.loadMore(intent.person)
            is FollowsIntent.More -> list(intent.side)?.loadMore()
            is FollowsIntent.Refresh -> {
                list(intent.side)?.refresh()
                loadProfile()
            }
            is FollowsIntent.Retry -> if (lists == null) loadProfile() else list(intent.side)?.load()
        }
    }

    private fun appear() {
        if (session.state.value.member == null || lists != null || loading?.isActive == true) return
        loadProfile()
    }

    private fun loadProfile() {
        if (loading?.isActive == true) return
        update { copy(error = null) }
        loading =
            viewModelScope.launch {
                follows.loadBlocked()
                when (val answer = people.load(username)) {
                    is AppResult.Success -> show(answer.value)
                    // The lists on screen say more than a failed refresh of two numbers.
                    is AppResult.Failure -> if (lists == null) update { copy(error = answer.error) }
                }
            }
    }

    private fun show(profile: Profile) {
        update {
            copy(
                followerCount = profile.counts.followers,
                followingCount = profile.counts.following,
                isOwn =
                    isOwn(
                        profile,
                        session.state.value.member
                            ?.id,
                    ),
                error = null,
            )
        }
        if (lists == null && session.state.value.member != null) open(profile.id)
    }

    private fun open(userId: String) {
        val scope = viewModelScope
        val opened =
            Lists(
                followers = PagedList(scope, people.followers(userId)) { it.id },
                following = PagedList(scope, people.following(userId)) { it.id },
            )
        lists = opened
        scope.launch { opened.followers.state.collect { update { copy(followers = it) } } }
        scope.launch { opened.following.state.collect { update { copy(following = it) } } }
        for (list in listOf(opened.followers, opened.following)) {
            scope.launch {
                list.state
                    .map { it.error?.isForbidden == true }
                    .distinctUntilChanged()
                    .collect { if (it) send(FollowsEffect.Close) }
            }
        }
        list(state.value.side)?.load()
    }

    private fun list(side: FollowsSide): PagedList<Author>? = if (side == FollowsSide.Followers) lists?.followers else lists?.following

    private fun isOwn(
        profile: Profile?,
        me: String?,
    ): Boolean = me != null && profile?.id == me
}

internal fun ImmutableList<Author>.removingRemoved(removed: Set<String>): ImmutableList<Author> =
    filter { it.id !in removed }.toImmutableList()
