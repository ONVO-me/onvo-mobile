package me.onvo.feature.rooms.support

import com.russhwolf.settings.MapSettings
import java.lang.reflect.Proxy
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.people.Author
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomEntry
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.rooms.parts.RoomChoices
import me.onvo.platform.network.NetworkStatus

/** Everything a test does not expect fails loudly. */
inline fun <reified T : Any> stub(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
    error("${T::class.simpleName}.${method.name} was not expected")
} as T

val offline: AppError = AppError.Network.NoConnection()
val broken: AppError = AppError.Network.ServerError(503)
val missing: AppError = AppError.Network.ClientError(404)

class FakeNetwork : NetworkStatus {
    override val isOnline = MutableStateFlow(true)
}

class FakeSession(
    isMember: Boolean = true,
) : SessionStore by stub() {
    override val state = MutableStateFlow<SessionState>(if (isMember) member() else SessionState.Guest)

    companion object {
        fun member(id: String = "me") = SessionState.Member(Author(id, "nora"))
    }
}

class FakeGames(
    vararg games: Game,
) : GamesRepository by stub() {
    val known = MutableStateFlow(games.associateBy { it.id })

    /** The pages of every list. */
    var pages = listOf(games.toList())
    var failure: AppError? = null
    val queries = mutableListOf<GameQuery>()
    val reports = mutableListOf<GameReportTarget>()
    var reportFailures = ArrayDeque<AppError>()

    /** Games that only an answer of the server makes known. */
    val hidden = mutableMapOf<String, Game>()

    override fun peek(id: String): Game? = known.value[id]

    override fun observe(id: String): Flow<Game?> = known.map { it[id] }

    override suspend fun load(id: String): AppResult<Game, AppError> {
        failure?.let { return AppResult.failure(it) }
        val game = hidden[id] ?: known.value[id] ?: return AppResult.failure(missing)
        known.value += id to game
        return AppResult.success(game)
    }

    override suspend fun loadCards(ids: Collection<String>): EmptyResult<AppError> {
        failure?.let { return AppResult.failure(it) }
        known.value += hidden.filterKeys { it in ids }
        return AppResult.success(Unit)
    }

    override fun games(query: GameQuery): PageSource<Game> {
        queries += query
        return PageSource { cursor ->
            val index = cursor?.toInt() ?: 0
            failure?.let { AppResult.failure(it) }
                ?: AppResult.success(Page(pages.getOrElse(index) { emptyList() }, "${index + 1}".takeIf { index + 1 < pages.size }))
        }
    }

    override suspend fun report(
        target: GameReportTarget,
        reason: String,
    ): EmptyResult<AppError> {
        reports += target
        return reportFailures.removeFirstOrNull()?.let { AppResult.failure(it) } ?: AppResult.success(Unit)
    }
}

class FakeRooms : RoomsRepository by stub() {
    /** The open public rooms by game. */
    var open = mapOf<String, List<Room>>()
    var version = 1
    var failure: AppError? = null

    /** The server wants fewer questions. */
    var isResting = false
    val asked = mutableListOf<List<String>>()

    /** Holds every answer back until it completes. */
    var gate: CompletableDeferred<Unit>? = null

    override fun peek(game: String): ImmutableList<Room>? = open[game]?.toImmutableList()

    override suspend fun refresh(game: String): AppResult<ImmutableList<Room>, AppError> =
        failure?.let { AppResult.failure(it) } ?: AppResult.success(open[game].orEmpty().toImmutableList())

    override suspend fun directory(
        games: List<String>,
        isRefresh: Boolean,
    ): AppResult<ImmutableList<RoomEntry>?, AppError> {
        asked += games
        gate?.await()
        failure?.let { return AppResult.failure(it) }
        if (isResting && isRefresh) return AppResult.success(null)
        return AppResult.success(games.flatMap { id -> open[id].orEmpty().map { RoomEntry(id, version, it) } }.toImmutableList())
    }

    val details = mutableMapOf<String, RoomDetails>()
    var problem: RoomProblem? = null
    var checks = 0

    override suspend fun check(
        game: Game,
        room: String,
    ): RoomCheck {
        checks += 1
        gate?.await()
        problem?.let { return RoomCheck.Failed(it) }
        val found = details[room] ?: open[game.id]?.find { it.id == room }?.let { RoomDetails(it) }
        return if (found == null) RoomCheck.Failed(RoomProblem.Gone) else RoomCheck.Found(found)
    }

    var plan: AppResult<RoomBenefits, AppError> = AppResult.success(free)

    override suspend fun benefits(game: String) = plan

    override val opened = MutableStateFlow<ImmutableList<OpenedRoom>>(persistentListOf())
    val ended = mutableListOf<String>()
    var endFailure: AppError? = null
    val codes = mutableMapOf<String, String>()

    override suspend fun end(
        game: String,
        room: String,
    ): EmptyResult<AppError> {
        endFailure?.let { return AppResult.failure(it) }
        ended += room
        return AppResult.success(Unit)
    }

    override fun remember(room: OpenedRoom) {
        opened.value = (opened.value + room).toImmutableList()
    }

    override fun forget(room: String) {
        opened.value = opened.value.filterNot { it.id == room }.toImmutableList()
    }

    override suspend fun checkOpened(): ImmutableList<OpenedRoom> = opened.value

    override fun code(room: String): String? = codes[room]

    override fun keepCode(
        room: String,
        code: String,
    ) {
        codes[room] = code
    }

    companion object {
        val free = RoomBenefits("free", voiceIncluded = false, hostedRooms = 2, playSessions = 4, lifetimeSeconds = 7200)
        val plus = RoomBenefits("plus", voiceIncluded = true, hostedRooms = 8, playSessions = 12)
    }
}

class FakeLibrary(
    private val played: List<Game> = emptyList(),
    private val saved: List<Game> = emptyList(),
) : LibraryRepository by stub() {
    override fun saved(query: GameQuery) = PageSource { AppResult.success(Page(saved)) }

    override fun played(query: GameQuery) = PageSource { AppResult.success(Page(played)) }
}

class FakeAccount(
    details: AccountDetails,
) : AccountRepository by stub() {
    override val account = MutableStateFlow<LoadState<AccountDetails>>(LoadState.Idle)
    private var server = details
    var failure: AppError? = null

    override suspend fun load(force: Boolean): AppResult<AccountDetails, AppError> {
        failure?.let { return AppResult.failure(it) }
        account.value = LoadState.Loaded(server)
        return AppResult.success(server)
    }

    override suspend fun updateProfile(changes: ProfileUpdate): EmptyResult<AppError> {
        failure?.let { return AppResult.failure(it) }
        server = server.copy(showRoom = changes.showRoom ?: server.showRoom)
        account.value = LoadState.Loaded(server)
        return AppResult.success(Unit)
    }
}

fun choices() = RoomChoices(MapSettings())
