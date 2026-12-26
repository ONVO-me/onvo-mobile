package me.onvo.feature.profile.page

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.offered
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.stories.StoriesRepository
import me.onvo.feature.profile.page.ProfileContract.Effect
import me.onvo.feature.profile.page.ProfileContract.GamesList
import me.onvo.feature.profile.page.ProfileContract.Intent
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.feature.profile.page.ProfileContract.Problem
import me.onvo.feature.profile.page.ProfileContract.State
import me.onvo.mvi.MviViewModel
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.posts.PostPlace
import me.onvo.shared.posts.list.PostListModel

/** One open profile: the person, their games and their lists. */
class ProfileViewModel(
    private val target: ProfileTarget,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    private val games: GamesRepository,
    private val posts: PostsRepository,
    private val engagement: EngagementRepository,
    private val stories: StoriesRepository,
    private val session: SessionStore,
    private val rooms: RoomsRepository,
    private val live: LiveUpdates,
    play: PlayCenter,
) : MviViewModel<State, Intent, Effect>(State(target = target)) {
    private val handle = target.handle

    /** Holds the lists of posts, which start over when the account closes or opens. */
    private var feedScope = newFeedScope()
    private val feeds = mutableMapOf<ProfileTab, PostListModel>()

    // The real list starts once the username is known.
    private val shelf = PagedList<Game>(viewModelScope, PageSource.fixed(emptyList()), prefetchDistance = 4) { it.id }
    private var shelfOf: String? = null

    private var loading: Job? = null
    private val waiting = PagedList(viewModelScope, follows.requests()) { it.id }

    /** Asks again every few seconds, but only while somebody looks at it. */
    val presence: StateFlow<Presence?> =
        combine(roomOnShow(), play.nowPlaying, session.state) { found, now, viewer ->
            found?.let { (room, game) -> Presence(room, game, now?.roomId == room.room.id, viewer is SessionState.Member) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private var hasStartedStory = false
    private var hasShownSuggested = false

    init {
        people.peek(handle)?.let(::show)
        viewModelScope.launch { session.state.collect(::showViewer) }
        viewModelScope.launch { people.observe(handle).filterNotNull().collect(::show) }
        viewModelScope.launch { shelf.state.collect(::showGames) }
        viewModelScope.launch { stories.tray.collect { showStories() } }
        viewModelScope.launch {
            waiting.state.collect { update { copy(requests = it.items, hasMoreRequests = it.hasMore) } }
        }
        viewModelScope.launch {
            state.map { it.isSelf && it.isMember }.distinctUntilChanged().collectLatest { isOwn ->
                if (!isOwn) return@collectLatest
                waiting.refresh()
                live.changes(AccountTopics.FollowRequests).collect { waiting.refresh() }
            }
        }
        viewModelScope.launch {
            // What the server hands out changes with a block and with a follow of a private account.
            state
                .map { it.profile?.access(it.isSelf) }
                .filterNotNull()
                .map { it == Profile.Access.Open }
                .distinctUntilChanged()
                .collect(::accessChanged)
        }
    }

    override fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Appeared -> appeared()
            Intent.Refresh -> refresh()
            is Intent.Choose -> update { copy(chosenTab = intent.tab) }
            is Intent.GameAppeared -> shelf.items.firstOrNull { it.id == intent.id }?.let(shelf::loadMore)
            Intent.MoreGames -> shelf.loadMore()
            is Intent.Pin -> pin(intent.gameId, intent.pinned)
            Intent.Followed -> followed()
        }
    }

    /** The posts of a tab. They load when their tab is opened. */
    fun feed(tab: ProfileTab): PostListModel? {
        val state = state.value
        val user = state.profile?.id
        if (user == null || !state.isOpen || tab == ProfileTab.Games) return null
        return feeds.getOrPut(tab) {
            val source =
                when (tab) {
                    ProfileTab.Answers -> posts.answers(user)
                    ProfileTab.Saved -> posts.bookmarks()
                    else -> posts.byUser(user, includeReplies = true)
                }
            // A new post belongs to the first list only.
            val place = if (tab == ProfileTab.Posts) PostPlace.Profile(user) else PostPlace.Bookmarks
            PostListModel(feedScope, place, source, posts, engagement).also { it.load() }
        }
    }

    // Loading

    private fun appeared() {
        if (loading?.isActive == true) return
        loading =
            viewModelScope.launch {
                launch { stories.refresh() }
                loadProfile()
            }
    }

    private fun refresh() {
        loading?.cancel()
        loading =
            viewModelScope.launch {
                update { copy(isRefreshing = true) }
                try {
                    val feed = feeds[state.value.tab]?.takeIf { state.value.isOpen }
                    val jobs =
                        listOfNotNull(
                            launch { stories.refresh(StoriesRepository.Reason.Changed) },
                            launch { loadProfile() },
                            shelfOf?.let { shelf.refresh() },
                            feed?.refresh(),
                        )
                    jobs.joinAll()
                } finally {
                    update { copy(isRefreshing = false) }
                }
            }
    }

    private suspend fun loadProfile(isRetry: Boolean = false) {
        // A number is an account, and games are found by name only.
        if (!handle.all(Char::isDigit)) loadGames(handle)
        when (val answer = people.load(handle)) {
            is AppResult.Success -> {
                show(answer.value)
                update { copy(isStale = false) }
                if (state.value.isOpen) {
                    startStory()
                    loadSuggested()
                }
            }
            is AppResult.Failure -> {
                val error = answer.error
                if (error is AppError.Network.RateLimited && !isRetry) {
                    delay(error.retryAfterSeconds?.coerceAtMost(MAX_WAIT)?.seconds ?: RETRY_AFTER)
                    return loadProfile(isRetry = true)
                }
                failed(error)
            }
        }
    }

    private fun failed(error: AppError) = update {
        when {
            // A page that is gone must not stay on screen. Any other failure keeps it.
            error.isNotFound -> copy(profile = null, problem = Problem.NotFound)
            error.isForbidden || profile == null -> copy(profile = null, problem = Problem.Failed(error))
            else -> copy(isStale = true)
        }
    }

    private fun show(profile: Profile) {
        val problem = if (profile.isAvailable) null else Problem.Closed(profile.username, profile.status)
        update { copy(profile = profile, person = profile.author, problem = problem).withGames(shelf.state.value) }
        showStories()
        if (profile.isAvailable) loadGames(profile.username)
    }

    private fun showViewer(session: SessionState) {
        val member = session as? SessionState.Member
        update { copy(me = member?.id, isMember = member != null, person = person ?: member?.author?.takeIf { target.isRoot }) }
        showStories()
    }

    // Games

    private fun loadGames(username: String) {
        if (shelfOf.equals(username, ignoreCase = true)) {
            shelf.load()
        } else {
            shelfOf = username
            shelf.change(games.games(GameQuery(creator = username)))
        }
    }

    private fun showGames(list: PagedState<Game>) = update {
        copy(gamesList = GamesList(list.hasMore, list.isLoadingMore, list.moreError)).withGames(list)
    }

    private fun State.withGames(list: PagedState<Game>): State {
        val creator = profile?.username ?: person?.username ?: return this
        return copy(games = ProfileGames.of(list.items, creator))
    }

    private fun pin(
        gameId: String,
        pinned: Boolean,
    ) {
        val before = shelf.items
        showPinned(gameId.takeIf { pinned })
        viewModelScope.launch {
            when (games.setPinned(gameId, pinned)) {
                is AppResult.Success -> send(Effect.Say(if (pinned) "profile.games.pinnedToast" else "profile.games.unpinnedToast"))
                is AppResult.Failure -> {
                    before.filter { it.pinned != (it.id == gameId && pinned) }.forEach(shelf::replace)
                    send(Effect.Say("editProfile.cover.pinError", isError = true))
                }
            }
        }
    }

    /** One game at most is pinned, so a new one takes the place of the old one. */
    private fun showPinned(gameId: String?) {
        shelf.items.filter { it.pinned != (it.id == gameId) }.forEach { shelf.replace(it.copy(pinned = it.id == gameId)) }
    }

    // Stories

    /** The tray knows which ones were watched. The profile only knows that there is one. */
    private fun showStories() = update {
        val person = profile?.takeIf { isOpen }
        copy(
            stories =
                person?.let {
                    ProfileStories.of(
                        it.id,
                        this@ProfileViewModel
                            .stories.tray.value.stories,
                        it.storyId,
                        Clock.System.now(),
                    )
                },
        )
    }

    private fun startStory() {
        val story = target.story ?: return
        if (hasStartedStory) return
        hasStartedStory = true
        send(Effect.ShowStory(story, null, state.value.profile?.username))
    }

    // Closing and opening

    private suspend fun accessChanged(isOpen: Boolean) {
        if (!isOpen) {
            // Nothing of a closed account stays.
            feedScope.cancel()
            feedScope = newFeedScope()
            feeds.clear()
            update { copy(suggested = null, showsSuggested = false, stories = null) }
            return
        }
        val id = state.value.profile?.id ?: return
        if (!follows.relationships.value.isBusy(id)) return
        // The page opens with the tap. What is asked before the server knows is empty.
        follows.relationships.first { !it.isBusy(id) }
        if (state.value.isOpen) refresh()
    }

    private fun newFeedScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext.job))

    // Around the person

    /** The room and its game. Both have to be there, or there is nothing to show. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun roomOnShow(): Flow<Pair<ProfileRoom, Game>?> = state
        .map { it.profile?.takeIf { profile -> it.isOpen && !profile.isPrivate }?.username }
        .distinctUntilChanged()
        .flatMapLatest { if (it == null) flowOf(null) else rooms.liveRoomOf(it) }
        .flatMapLatest { room ->
            if (room == null) flowOf(null) else games.card(room.game).map { card -> card.value?.let { room to it } }
        }

    private suspend fun loadSuggested() {
        val now = state.value
        val profile = now.profile ?: return
        if (!now.isMember || now.isSelf || now.suggested != null) return
        val found = SuggestedPeople.load(people, similarTo = profile.id) ?: return
        val offered = found.people.offered(now.me, follows.relationships.value).filter { it.id != profile.id }
        if (offered.isNotEmpty() && state.value.isOpen) update { copy(suggested = found.copy(people = offered.toImmutableList())) }
    }

    private fun followed() {
        if (hasShownSuggested || state.value.suggested == null) return
        hasShownSuggested = true
        update { copy(showsSuggested = true) }
    }

    private companion object {
        const val MAX_WAIT = 30L
        val RETRY_AFTER = 10.seconds
    }
}
