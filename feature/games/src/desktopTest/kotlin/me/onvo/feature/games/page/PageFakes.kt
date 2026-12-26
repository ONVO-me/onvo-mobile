package me.onvo.feature.games.page

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentList
import me.onvo.domain.games.CommentResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.games.GameViewer
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.games.MoreGames
import me.onvo.domain.games.RatingsRepository
import me.onvo.domain.games.ReleaseNotice
import me.onvo.domain.games.StoreSections
import me.onvo.domain.people.Author
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.PreparedRoom
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomEntry
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.rooms.RoomRoster
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.platform.network.NetworkStatus
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession

val notFound = AppError.Network.ClientError(404)
val offline = AppError.Network.NoConnection()

fun mosslight(
    id: String = "mosslight",
    version: Int = 1,
    guests: Boolean = false,
    creatorId: String = "7",
    creator: String = "lina",
) = Game(
    id = id,
    version = version,
    manifest = GameManifest(title = "Mosslight", category = GameCategory.Adventure, online = true, capacity = 8, guests = guests),
    creator = creator,
    creatorProfile = GameCreator(id = creatorId, displayName = "Lina"),
    ratingAverage = 4.0,
    ratingCount = 4,
    ratingDistribution = persistentListOf(0, 4, 0, 0, 0),
    replyCount = 3,
)

fun comment(
    id: Int,
    body: String = "text",
    mine: Boolean = false,
    replies: Int = 0,
) = GameComment(id = "$id", body = body, username = if (mine) "me" else "maya", mine = mine, replyCount = replies, likes = 2)

/** Everything a game page talks to, without a server. Behaves like the repositories promise to. */
class PageWorld(
    member: Author? = Author(id = "1", username = "me"),
) {
    val games = FakeGames()
    val ratings = FakeRatings(games)
    val comments = FakeComments()
    val library = FakeLibrary(games)
    val rooms = FakeRooms()
    val people = FakePeople()
    val follows = FakeFollows()
    val session = FakeSession(member)
    val play = FakePlay()
    val network = FakeNetwork()

    val sources = GamePageSources(games, ratings, comments, library, rooms, people, follows, session, play, network)
}

class FakeNetwork : NetworkStatus {
    override val isOnline = MutableStateFlow(true)
}

class FakeGames : GamesRepository {
    val known = MutableStateFlow<Map<String, Game>>(emptyMap())

    /** What the server says. */
    val server = mutableMapOf<String, AppResult<Game, AppError>>()

    /** What the phone kept from the last visit. */
    val saved = mutableMapOf<String, Game>()
    var others = MoreGames()
    val loads = mutableListOf<String>()
    var pinAnswer: EmptyResult<AppError> = AppResult.success(Unit)

    fun serve(game: Game) {
        server[game.id] = AppResult.success(game)
    }

    override fun peek(id: String): Game? = known.value[id]

    override fun observe(id: String): Flow<Game?> = known.map { it[id] }

    override fun observeAll(games: List<Game>): Flow<ImmutableList<Game>> =
        known.map { now -> games.map { now[it.id] ?: it }.toImmutableList() }

    override fun card(id: String): Flow<LoadState<Game>> = emptyFlow()

    override suspend fun load(id: String): AppResult<Game, AppError> {
        loads += id
        val answer = server[id] ?: AppResult.failure(notFound)
        if (answer is AppResult.Success) known.update { it + (id to answer.value) }
        unavailable.update { if (answer == AppResult.failure(notFound)) (it + id).toImmutableSet() else (it - id).toImmutableSet() }
        return answer
    }

    override suspend fun loadCards(ids: Collection<String>): EmptyResult<AppError> = AppResult.success(Unit)

    override fun live(id: String): Flow<LoadState<Game>> = flow {
        saved[id]?.let { card -> known.update { if (id in it) it else it + (id to card) } }
        when (val answer = load(id)) {
            is AppResult.Success -> emit(LoadState.Loaded(answer.value))
            is AppResult.Failure -> emit(LoadState.Failed(answer.error))
        }
        awaitCancellation()
    }

    override val unavailable = MutableStateFlow<ImmutableSet<String>>(persistentSetOf())
    override val store: StateFlow<StoreSections> = MutableStateFlow(StoreSections())

    override suspend fun loadStore(isForced: Boolean): EmptyResult<AppError> = AppResult.success(Unit)

    override fun games(query: GameQuery): PageSource<Game> = PageSource { AppResult.success(Page(emptyList())) }

    override suspend fun moreLike(game: Game): MoreGames = others

    override suspend fun files(id: String): AppResult<GamePackage, AppError> = AppResult.failure(notFound)

    override fun releases(id: String): Flow<ReleaseNotice> = emptyFlow()

    override suspend fun countPlay(
        id: String,
        version: Int,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun setPinned(
        id: String,
        isPinned: Boolean,
    ): EmptyResult<AppError> {
        if (pinAnswer is AppResult.Success) known.update { it + (id to it.getValue(id).copy(pinned = isPinned)) }
        return pinAnswer
    }

    override suspend fun report(
        target: GameReportTarget,
        reason: String,
    ): EmptyResult<AppError> = AppResult.success(Unit)
}

class FakeRatings(
    private val games: FakeGames,
) : RatingsRepository {
    val viewer = MutableStateFlow<GameViewer?>(GameViewer())
    val sent = mutableListOf<Int?>()
    var answer: EmptyResult<AppError> = AppResult.success(Unit)

    override fun observe(game: String): Flow<GameViewer?> = viewer

    override suspend fun load(game: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun rate(
        game: String,
        stars: Int?,
    ): EmptyResult<AppError> {
        sent += stars
        if (answer is AppResult.Success) {
            games.known.update { it + (game to it.getValue(game).replaceVote(viewer.value?.rating, stars)) }
            viewer.update { it?.copy(rating = stars) }
        }
        return answer
    }
}

class FakeLibrary(
    private val games: FakeGames,
) : LibraryRepository {
    var answer: EmptyResult<AppError> = AppResult.success(Unit)

    override fun saved(query: GameQuery): PageSource<Game> = PageSource { AppResult.success(Page(emptyList())) }

    override fun played(query: GameQuery): PageSource<Game> = saved(query)

    override suspend fun setSaved(
        game: Game,
        isSaved: Boolean,
    ): EmptyResult<AppError> {
        if (answer is AppResult.Success) games.known.update { it + (game.id to it.getValue(game.id).copy(saved = isSaved)) }
        return answer
    }

    override val savedChanges: StateFlow<ImmutableMap<String, Boolean>> = MutableStateFlow(persistentMapOf())
    override val storedChanges: StateFlow<Int> = MutableStateFlow(0)
    override val justPlayed: StateFlow<ImmutableList<String>> = MutableStateFlow(persistentListOf())
}

class FakeComments : GameCommentsRepository {
    /** Pages of the server, newest first. */
    var pages: List<List<GameComment>> = emptyList()
    val replies = mutableMapOf<String, List<GameComment>>()
    var error: AppError? = null
    var onSend: () -> CommentResult = { CommentResult.Failed(offline) }
    val opened = mutableListOf<String>()
    var refreshes = 0
    var likeAnswer: EmptyResult<AppError> = AppResult.success(Unit)
    private var loaded = 0
    private val now = MutableStateFlow(GameDiscussion("mosslight"))
    private val text = MutableStateFlow(CommentDraft())

    private fun answer(): EmptyResult<AppError> = error?.let { AppResult.failure(it) } ?: AppResult.success(Unit)

    private fun showPages(count: Int) {
        loaded = count
        val list =
            CommentList(
                pages.take(count).flatten().toImmutableList(),
                isLoaded = error == null,
                hasMore = count < pages.size,
                error = error,
            )
        now.update { it.copy(comments = list, viewer = GameViewer()) }
    }

    override fun observe(game: String): StateFlow<GameDiscussion> = now

    override suspend fun refresh(game: String): EmptyResult<AppError> {
        refreshes += 1
        showPages(1)
        return answer()
    }

    override suspend fun loadMore(game: String): EmptyResult<AppError> {
        showPages(loaded + 1)
        return answer()
    }

    override suspend fun openThread(
        game: String,
        comment: String,
    ): EmptyResult<AppError> {
        opened += comment
        val thread = CommentList(replies[comment].orEmpty().toImmutableList(), isLoaded = true)
        now.update {
            it.copy(
                threads = (it.threads + (comment to thread)).toImmutableMap(),
                openThreads = (it.openThreads + comment).toImmutableSet(),
            )
        }
        return AppResult.success(Unit)
    }

    override fun closeThread(
        game: String,
        comment: String,
    ) = now.update { it.copy(openThreads = (it.openThreads - comment).toImmutableSet()) }

    override suspend fun loadMoreReplies(
        game: String,
        comment: String,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override fun draft(game: String): StateFlow<CommentDraft> = text

    override fun setDraft(
        game: String,
        draft: CommentDraft,
    ) {
        text.value = draft
    }

    override suspend fun send(game: String): CommentResult = onSend().also { if (it is CommentResult.Sent) text.value = CommentDraft() }

    override suspend fun setLiked(
        game: String,
        comment: String,
        isLiked: Boolean,
    ): EmptyResult<AppError> = likeAnswer

    override suspend fun delete(
        game: String,
        comment: String,
    ): EmptyResult<AppError> = answer()

    override fun forget(
        game: String,
        comment: String,
    ) = now.update { now ->
        val left =
            now.comments.items
                .filterNot { it.id == comment }
                .toImmutableList()
        now.copy(comments = now.comments.copy(items = left))
    }
}

class FakeRooms : RoomsRepository {
    val live = MutableStateFlow<LoadState<ImmutableList<Room>>>(LoadState.Loaded(persistentListOf()))
    val watched = mutableListOf<String>()
    var refreshAnswer: AppResult<ImmutableList<Room>, AppError> = AppResult.success(persistentListOf())

    override fun peek(game: String): ImmutableList<Room>? = null

    override fun live(game: String): Flow<LoadState<ImmutableList<Room>>> {
        watched += game
        return live
    }

    override fun liveRoom(
        game: String,
        room: String,
    ): Flow<LoadState<Room>> = emptyFlow()

    override suspend fun refresh(game: String): AppResult<ImmutableList<Room>, AppError> = refreshAnswer

    override suspend fun directory(
        games: List<String>,
        isRefresh: Boolean,
    ): AppResult<ImmutableList<RoomEntry>?, AppError> = AppResult.success(null)

    override suspend fun check(
        game: Game,
        room: String,
    ): RoomCheck = RoomCheck.Failed(RoomProblem.Gone)

    override fun liveRoomOf(member: String): Flow<ProfileRoom?> = emptyFlow()

    override suspend fun benefits(game: String): AppResult<RoomBenefits, AppError> = AppResult.failure(notFound)

    override suspend fun prepare(
        game: String,
        options: RoomOptions,
    ): AppResult<PreparedRoom, AppError> = AppResult.failure(notFound)

    override suspend fun cancelQueue(game: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun roster(
        game: String,
        room: String,
    ): AppResult<RoomRoster, AppError> = AppResult.failure(notFound)

    override suspend fun end(
        game: String,
        room: String,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override val opened: StateFlow<ImmutableList<OpenedRoom>> = MutableStateFlow(persistentListOf())

    override fun remember(room: OpenedRoom) = Unit

    override fun forget(room: String) = Unit

    override suspend fun checkOpened(): ImmutableList<OpenedRoom> = persistentListOf()

    override fun code(room: String): String? = null

    override fun keepCode(
        room: String,
        code: String,
    ) = Unit
}

class FakePlay : PlayCenter {
    override val stage = MutableStateFlow(PlayStage.None)
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    override val pendingSwitch: StateFlow<PlayRequest?> = MutableStateFlow(null)
    override val roomEntry: StateFlow<RoomEntryStatus> = MutableStateFlow(RoomEntryStatus.Idle)
    val requests = mutableListOf<PlayRequest>()
    val prefetched = mutableListOf<String>()

    override fun open(request: PlayRequest) {
        requests += request
        stage.value = PlayStage.FullScreen
    }

    override fun confirmSwitch() = Unit

    override fun cancelSwitch() = Unit

    override fun minimize() {
        stage.value = PlayStage.Minimized
    }

    override fun expand() {
        stage.value = PlayStage.FullScreen
    }

    override fun close() {
        stage.value = PlayStage.None
    }

    override fun cancelRoomEntry() = Unit

    override suspend fun leaveRoom() = Unit

    override suspend fun endRoom(): Boolean = true

    override fun showInvite() = Unit

    override fun setMicOn(isOn: Boolean) = Unit

    override fun prefetch(gameId: String) {
        prefetched += gameId
    }
}
