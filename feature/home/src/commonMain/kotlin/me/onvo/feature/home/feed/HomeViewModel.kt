package me.onvo.feature.home.feed

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedPhase
import me.onvo.core.result.AppResult
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.posts.PostPlace
import me.onvo.shared.posts.list.PostListModel

/**
 * The two feeds of Home, or the public one for guests. One view model belongs to one account:
 * somebody who signs in gets another one.
 */
class HomeViewModel(
    private val posts: PostsRepository,
    private val engagement: EngagementRepository,
    private val people: PeopleRepository,
    follows: FollowsRepository,
    session: SessionStore,
    private val clock: TimeSource = TimeSource.Monotonic,
) : MviViewModel<HomeState, HomeIntent, HomeEffect>(HomeState(me = session.me)) {
    val forYou = PostListModel(viewModelScope, PostPlace.Home, posts.home(), posts, engagement)
    val following = PostListModel(viewModelScope, PostPlace.Following, posts.following(), posts, engagement)
    val latest = PostListModel(viewModelScope, PostPlace.Latest, posts.latest(), posts, engagement)

    private val isAtTop = mutableMapOf<HomeFeed, Boolean>()
    private val refreshing = mutableMapOf<HomeFeed, Job>()

    /** A new ranking that waits behind the button, with its first page. */
    private var waiting: PageSource<Post>? = null
    private var leftAt: TimeMark? = null
    private var reached: String? = null
    private var followsChanged = false

    init {
        forYou.state.onEach { update { copy(forYou = it) } }.launchIn(viewModelScope)
        following.state.onEach { update { copy(following = it) } }.launchIn(viewModelScope)
        latest.state.onEach { update { copy(latest = it) } }.launchIn(viewModelScope)
        session.state
            .map { it.member?.author }
            .distinctUntilChanged()
            .onEach { update { copy(me = it) } }
            .launchIn(viewModelScope)
        follows.relationships
            .map { it.follows to it.blocks }
            .distinctUntilChanged()
            .drop(1)
            .onEach { relationshipsChanged() }
            .launchIn(viewModelScope)
        if (state.value.isMember) loadSuggestions() else latest.load()
    }

    fun list(feed: HomeFeed): PostListModel = if (feed == HomeFeed.ForYou) forYou else following

    override fun onIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.Show -> show(intent.feed)
            is HomeIntent.Refresh -> refresh(intent.feed)
            is HomeIntent.ShowNewPosts -> showNewPosts(intent.feed)
            is HomeIntent.AtTop -> isAtTop[intent.feed] = intent.isAtTop
            is HomeIntent.AppLeft -> appLeft(intent.reached)
            HomeIntent.AppCameBack -> appCameBack()
        }
    }

    private fun show(feed: HomeFeed) {
        update { copy(feed = feed) }
        if (!state.value.isMember) return
        if (feed == HomeFeed.Following && followsChanged && following.hasAnswer) reloadFollowing() else list(feed).load()
    }

    /** A pull, or a tap on the tab at the top. Several wishes at once share one new ranking. */
    private fun refresh(feed: HomeFeed) {
        if (refreshing[feed]?.isActive == true) return
        refreshing[feed] =
            viewModelScope.launch {
                update { copy(renewing = renewing.add(feed), newPosts = newPosts.remove(feed)) }
                try {
                    when {
                        !state.value.isMember -> renew(latest)
                        feed == HomeFeed.ForYou -> renewRanking()
                        else -> reloadFollowing().join()
                    }
                    if (state.value.isMember && state.value.suggested == null) loadSuggestions()
                } finally {
                    update { copy(renewing = renewing.remove(feed)) }
                }
            }
    }

    private suspend fun renew(list: PostListModel) {
        list.refresh().join()
        list.state.value.refreshError
            ?.let { send(HomeEffect.RefreshFailed(it)) }
    }

    /** The old rows stay until the new ranking is there, and then none of them does. */
    private suspend fun renewRanking() {
        waiting = null
        if (!forYou.hasAnswer) {
            forYou.load().join()
            return
        }
        val source = posts.home()
        when (val first = source.load(null)) {
            is AppResult.Success -> forYou.change(source.startingWith(first.value)).join()
            is AppResult.Failure -> send(HomeEffect.RefreshFailed(first.error))
        }
    }

    private fun reloadFollowing(): Job = viewModelScope.launch {
        // After an unfollow the older pages are wrong too, so nothing of them may stay.
        if (followsChanged && following.hasAnswer) {
            followsChanged = false
            following.change(posts.following()).join()
        } else {
            following.refresh().join()
        }
        following.state.value.refreshError
            ?.let { send(HomeEffect.RefreshFailed(it)) }
    }

    private fun loadSuggestions() {
        viewModelScope.launch { SuggestedPeople.load(people)?.let { update { copy(suggested = it) } } }
    }

    // Coming back

    private fun appLeft(reached: String?) {
        this.reached = reached
        if (leftAt == null) leftAt = clock.markNow()
        engagement.flush()
    }

    private fun appCameBack() {
        val away = leftAt?.elapsedNow() ?: return
        leftAt = null
        val feed = state.value.feed
        if (away < 5.minutes || !state.value.isMember || !list(feed).hasAnswer) return
        // Somebody who is reading further down keeps their place. The new page waits behind a button.
        if (isAtTop[feed] != false) refresh(feed) else lookForNewPosts(feed)
    }

    private fun lookForNewPosts(feed: HomeFeed) {
        viewModelScope.launch {
            val source = if (feed == HomeFeed.ForYou) posts.home() else posts.following()
            val page = (source.load(null) as? AppResult.Success)?.value ?: return@launch
            val first = page.items.firstOrNull() ?: return@launch
            val rows = state.value.posts(feed).items
            val last = rows.indexOfFirst { it.id == reached }.coerceAtLeast(0)
            if (rows.take(last + 1).any { it.postId == first.postId }) return@launch
            if (feed == HomeFeed.ForYou) waiting = source.startingWith(page)
            update { copy(newPosts = newPosts.add(feed)) }
        }
    }

    private fun showNewPosts(feed: HomeFeed) {
        update { copy(newPosts = newPosts.remove(feed)) }
        val ready = waiting.takeIf { feed == HomeFeed.ForYou }
        waiting = null
        viewModelScope.launch {
            if (ready != null) {
                forYou.change(ready).join()
            } else {
                refresh(feed)
                refreshing[feed]?.join()
            }
            send(HomeEffect.ScrollToTop(feed))
        }
    }

    /** Somebody was followed, unfollowed or blocked. */
    private fun relationshipsChanged() {
        followsChanged = true
        // Somebody in the middle of the list keeps their place until they come back to it.
        if (state.value.feed == HomeFeed.Following && isAtTop[HomeFeed.Following] != false && following.hasAnswer) reloadFollowing()
    }

    private val PostListModel.hasAnswer: Boolean get() = state.value.phase == PagedPhase.Loaded
}

/** The same source for a list, with a first page that is there already. */
internal fun <T> PageSource<T>.startingWith(page: Page<T>): PageSource<T> {
    var ready: Page<T>? = page
    return PageSource { cursor ->
        val first = ready.takeIf { cursor == null }
        if (first == null) {
            load(cursor)
        } else {
            ready = null
            AppResult.Success(first)
        }
    }
}
