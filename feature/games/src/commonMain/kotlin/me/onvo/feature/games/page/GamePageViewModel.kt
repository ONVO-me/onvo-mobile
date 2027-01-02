package me.onvo.feature.games.page

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.games.MoreGames
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.games.RatingsRepository
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.play.PlayActivityApi
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayMessage
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.openLink
import me.onvo.domain.play.play
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.games.replies.RepliesModel
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.GameFocus
import me.onvo.navigation.SignInReason
import me.onvo.platform.network.NetworkStatus

/** What the page asks the app for. */
class GamePageSources(
    val games: GamesRepository,
    val ratings: RatingsRepository,
    val comments: GameCommentsRepository,
    val library: LibraryRepository,
    val rooms: RoomsRepository,
    val people: PeopleRepository,
    val follows: FollowsRepository,
    val session: SessionStore,
    val play: PlayCenter,
    val network: NetworkStatus,
)

/**
 * One game page, also the one behind a private link. The game, the vote, the rooms and the
 * conversation belong to repositories, so a change made elsewhere shows here as well.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GamePageViewModel(
    private val id: String,
    private val sources: GamePageSources,
    activity: PlayActivityApi? = null,
) : MviViewModel<GamePageState, GamePageIntent, GamePageEffect>(sources.firstState(id)) {
    private val games = sources.games
    private val play = sources.play
    private val replies =
        RepliesModel(id, viewModelScope, sources.comments, games, sources.ratings, sources.session) { send(GamePageEffect.Replies(it)) }

    /** Everything that starts the questions to the server again when it changes. */
    private data class Attention(
        val isWatching: Boolean,
        val isOnline: Boolean,
        val member: String?,
    )

    private val visibility = MutableStateFlow(GamePageIntent.Watch(false))
    private val moreGames = MutableStateFlow(MoreGames())

    /** The release the server told about. A card from yesterday that opened the page is no news. */
    private var liveVersion: Int? = null
    private var votesOnTheirWay = 0

    init {
        if (activity != null) viewModelScope.launch { observeListing(activity) }
        viewModelScope.launch { follow() }
        viewModelScope.launch { replies.state.collect { update { copy(replies = it) } } }
        viewModelScope.launch { followMoreGames() }
        viewModelScope.launch {
            // Nobody looks at the page behind a running game.
            combine(
                visibility,
                play.stage,
                sources.network.isOnline,
                sources.session.state.map {
                    it.member?.id
                },
            ) { visible, stage, isOnline, member ->
                Attention(visible.isOn && stage != PlayStage.FullScreen, isOnline, member)
            }.distinctUntilChanged().collectLatest { if (it.isWatching) watch() }
        }
        viewModelScope.launch {
            // The server leaves out what a blocked person wrote.
            sources.follows.relationships
                .map { it.blocked }
                .distinctUntilChanged()
                .drop(1)
                .collect { replies.refresh() }
        }
        viewModelScope.launch {
            // So that the tap on Play starts the game at once.
            state
                .map { page -> page.game?.version?.takeIf { page.phase == GamePagePhase.Ready } }
                .filterNotNull()
                .distinctUntilChanged()
                .collect {
                    play.warmUp()
                    play.prefetch(id)
                }
        }
    }

    // One foreground detail screen, independent of prefetch, refresh and recomposition.
    @OptIn(ExperimentalUuidApi::class)
    private suspend fun observeListing(activity: PlayActivityApi) {
        val (version, login) =
            combine(
                visibility,
                play.stage,
                state,
                sources.session.state,
                sources.network.isOnline,
            ) { visible, stage, page, session, online ->
                if (!visible.isOn || visible.directPlay || !online || stage == PlayStage.FullScreen) return@combine null
                if (page.phase != GamePagePhase.Ready || page.game == null) return@combine null
                when (session) {
                    SessionState.Guest -> page.game.version to null
                    is SessionState.Member -> page.game.version to SessionGeneration.current.toString()
                    else -> null
                }
            }.filterNotNull().first()
        val source = if (GameID.isLink(id)) "link" else "unknown"
        val event = PlayMessage.Event(Uuid.random().toString(), version, source, "game.open")
        try {
            withTimeoutOrNull(6.seconds) { activity.send(id, login, event) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A failed observation cannot affect a listing or its Play action.
        }
    }

    // Reading

    /** Values that somebody else keeps fresh. */
    private fun CoroutineScope.followViewer() {
        launch {
            combine(sources.session.state, sources.ratings.observe(id)) { session, viewer -> session.member?.author to viewer }
                .collect { (me, viewer) -> update { copy(me = me, viewer = viewer, creator = creator.takeIf { me != null }) } }
        }
        launch {
            combine(play.stage, play.nowPlaying) { stage, now -> stage to now }.collect { (stage, now) ->
                update {
                    copy(
                        isRunning = now?.gameId == id,
                        isMinimized = stage == PlayStage.Minimized && now?.gameId == id,
                        hasCapsule = stage == PlayStage.Minimized,
                        currentRoom = now?.roomId,
                    )
                }
            }
        }
    }

    private suspend fun follow() = coroutineScope {
        followViewer()
        launch { play.downloadSize(id).collect { update { copy(downloadSize = it) } } }
        launch { sources.network.isOnline.collect { update { copy(isOnline = it) } } }
        launch {
            games.observe(id).filterNotNull().collect { game ->
                // A link may have been turned off since its card was loaded.
                if (!GameID.isLink(id) || liveVersion != null) show(game)
            }
        }
    }

    private fun show(game: Game) {
        val live = liveVersion
        if (live != null && game.version > live) {
            liveVersion = game.version
            send(GamePageEffect.Updated)
        }
        update { copy(game = game, phase = if (isGone) phase else GamePagePhase.Ready) }
    }

    private suspend fun watch() = coroutineScope {
        launch { load() }
        launch { games.live(id).collect { if (it is LoadState.Failed) fail(it.problem) } }
        launch {
            state
                .map { it.game?.online == true && !it.isGone }
                .distinctUntilChanged()
                .flatMapLatest(
                    ::liveRooms,
                ).collect { showRooms(it) }
        }
        launch { replies.refresh() }
        launch { loadCreator() }
        launch { loadMore() }
    }

    private fun liveRooms(hasRooms: Boolean) = if (hasRooms) sources.rooms.live(id) else emptyFlow()

    private fun showRooms(answer: LoadState<ImmutableList<Room>>) = update {
        // A failed question does not empty the list.
        if (answer is LoadState.Loaded || rooms !is LoadState.Loaded) copy(rooms = answer) else this
    }

    private suspend fun load() {
        when (val answer = games.load(id)) {
            is AppResult.Success -> {
                val game = answer.value
                if ((liveVersion ?: game.version) >= game.version) liveVersion = game.version
                update { copy(phase = GamePagePhase.Ready) }
                show(game)
            }
            is AppResult.Failure -> fail(answer.error)
        }
    }

    private fun fail(error: AppError) = update {
        when {
            error.isNotFound -> copy(phase = GamePagePhase.Gone)
            game == null -> copy(phase = GamePagePhase.Failed(error))
            // What is known stays on screen.
            else -> this
        }
    }

    /** How the member and the creator stand to each other. */
    private suspend fun loadCreator() {
        val game = state.map { it.game }.filterNotNull().first()
        if (sources.session.state.value.member == null || state.value.isCreator) return
        val profile = (sources.people.load(game.creatorProfile.id) as? AppResult.Success)?.value ?: return
        update { copy(creator = profile.author) }
    }

    private suspend fun loadMore() {
        if (moreGames.value.games.isNotEmpty()) return
        val game = state.map { it.game }.filterNotNull().first()
        moreGames.value = games.moreLike(game)
    }

    /** Without the games of blocked people, and without games that are gone. */
    private suspend fun followMoreGames() {
        val fresh: Flow<MoreGames> = moreGames.flatMapLatest { more -> games.observeAll(more.games).map { more.copy(games = it) } }
        combine(fresh, games.unavailable, sources.follows.relationships) { more, gone, people ->
            more.copy(games = more.games.filter { it.id !in gone && !people.isBlocked(it.creatorProfile.id) }.toImmutableList())
        }.collect { update { copy(more = it) } }
    }

    private fun refresh() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                coroutineScope {
                    launch { load() }
                    launch { replies.refresh() }
                    launch { if (state.value.game?.online == true) sources.rooms.refresh(id) }
                }
            } finally {
                update { copy(isRefreshing = false) }
            }
        }
    }

    // Acting

    override fun onIntent(intent: GamePageIntent) {
        when (intent) {
            is GamePageIntent.Watch -> visibility.value = intent
            is GamePageIntent.Arrive -> arrive(intent.focus)
            GamePageIntent.Arrived -> update { copy(destination = null) }
            GamePageIntent.Refresh -> refresh()
            GamePageIntent.Retry -> {
                update { copy(phase = GamePagePhase.Loading) }
                viewModelScope.launch { load() }
            }
            GamePageIntent.RetryRooms -> retryRooms()
            GamePageIntent.Play -> startPlaying()
            GamePageIntent.ToggleSaved -> asMember(SignInReason.Save, intent) { toggleSaved() }
            is GamePageIntent.Rate -> asMember(SignInReason.Rate, intent) { rate(intent.stars) }
            GamePageIntent.TogglePinned -> togglePinned()
            GamePageIntent.RemoveDownload -> viewModelScope.launch { send(GamePageEffect.DownloadRemoved(play.removeDownload(id))) }
            is GamePageIntent.Replies -> replies.onIntent(intent.intent)
        }
    }

    /** The session may be a moment ahead of the state that is on screen. */
    private fun asMember(
        reason: SignInReason,
        intent: GamePageIntent,
        action: () -> Unit,
    ) {
        if (sources.session.state.value.member != null) action() else send(GamePageEffect.SignIn(reason, intent))
    }

    private fun startPlaying() {
        val game = state.value.game ?: return
        if (state.value.isGone) return
        when {
            state.value.isMinimized -> play.expand()
            game.isInteractive -> asMember(SignInReason.General, GamePageIntent.Play) { play.openLink(PersonalLinkSpot(id, null)) }
            game.allowsGuests -> play.play(id)
            else -> asMember(SignInReason.General, GamePageIntent.Play) { play.play(id) }
        }
    }

    /** Waits for the first answers, but not forever: later the page must not move by itself. */
    private fun arrive(focus: GameFocus) {
        viewModelScope.launch {
            withTimeoutOrNull(ARRIVAL) {
                val page =
                    state.first { page ->
                        page.isGone || (page.phase == GamePagePhase.Ready && (focus != GameFocus.Replies || page.replies.hasAnswered))
                    }
                if (page.isGone) return@withTimeoutOrNull
                if (focus == GameFocus.Play) startPlaying() else update { copy(destination = focus) }
            }
        }
    }

    private fun retryRooms() {
        update { copy(rooms = LoadState.Loading) }
        viewModelScope.launch {
            val answer = sources.rooms.refresh(id)
            showRooms(
                if (answer is AppResult.Success) LoadState.Loaded(answer.value) else LoadState.Failed((answer as AppResult.Failure).error),
            )
        }
    }

    private fun toggleSaved() {
        val game = state.value.game ?: return
        val isOn = !game.isSaved
        send(GamePageEffect.Saved(isOn))
        viewModelScope.launch {
            val answer = sources.library.setSaved(game, isOn)
            if (answer is AppResult.Failure) send(GamePageEffect.SaveFailed(answer.error))
        }
    }

    private fun rate(stars: Int?) {
        if (!state.value.canRate || stars == state.value.vote) return
        votesOnTheirWay += 1
        viewModelScope.launch {
            val answer = sources.ratings.rate(id, stars)
            votesOnTheirWay -= 1
            // Several quick taps end together. The last one speaks for all of them.
            if (votesOnTheirWay == 0 && answer is AppResult.Failure) send(GamePageEffect.RateFailed(answer.error))
        }
    }

    private fun togglePinned() {
        val game = state.value.game?.takeIf { state.value.canManage } ?: return
        val isOn = !game.pinned
        viewModelScope.launch {
            val answer = games.setPinned(id, isOn)
            send(if (answer is AppResult.Failure) GamePageEffect.PinFailed(answer.error) else GamePageEffect.Pinned(isOn))
        }
    }

    private companion object {
        val ARRIVAL = 15.seconds
    }
}

/** What is known without asking, so that the page grows out of a card that is already complete. */
private fun GamePageSources.firstState(id: String): GamePageState {
    val card = if (GameID.isLink(id)) null else games.peek(id)
    return GamePageState(
        id = id,
        phase = if (card == null) GamePagePhase.Loading else GamePagePhase.Ready,
        game = card,
        me =
            session.state.value.member
                ?.author,
        rooms = rooms.peek(id)?.let { LoadState.Loaded(it) } ?: LoadState.Loading,
        isOnline = network.isOnline.value,
    )
}
