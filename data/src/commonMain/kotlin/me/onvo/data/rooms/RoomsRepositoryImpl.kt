package me.onvo.data.rooms

import io.ktor.client.HttpClient
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.games.GameBook
import me.onvo.data.games.Shared
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.PreparedRoom
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomEntry
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.rooms.RoomRoster
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.rooms.roomOrder
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member

/** @param scope lives as long as the app. */
class RoomsRepositoryImpl(
    private val api: Api,
    http: HttpClient,
    private val book: GameBook,
    private val games: GamesRepository,
    store: KvStore,
    private val session: StateFlow<SessionState>,
    private val scope: CoroutineScope,
    private val wallClock: () -> Instant = Clock.System::now,
) : RoomsRepository {
    private val pace = RoomPace(book::now)
    private val door = RoomDoor(api, http, scope)
    private val member: String? get() = session.value.member?.id

    // The public rooms of games

    private data class Known(
        val state: LoadState<ImmutableList<Room>> = LoadState.Idle,
        val readAt: Long? = null,
    )

    private val lists = MutableStateFlow<PersistentMap<String, Known>>(persistentMapOf())
    private val listLoads = Shared<String, ImmutableList<Room>>(scope)

    private val gameWatch =
        Watch<String>(
            scope = scope,
            every = RoomPace.STEP,
            pace = pace,
            age = { game -> lists.value[game]?.readAt?.let { book.now() - it } },
            load = ::readAll,
        )

    override fun peek(game: String): ImmutableList<Room>? = lists.value[game]?.state?.value

    override fun live(game: String): Flow<LoadState<ImmutableList<Room>>> = gameWatch.keepFresh(
        game,
        lists.map { known -> known[game]?.state.orLoading() }.distinctUntilChanged(),
    )

    override fun liveRoom(
        game: String,
        room: String,
    ): Flow<LoadState<Room>> = live(game)
        .map { state ->
            when (state) {
                is LoadState.Loaded -> state.content.firstOrNull { it.id == room }?.let { LoadState.Loaded(it) } ?: LoadState.Failed(gone)
                is LoadState.Failed -> state
                LoadState.Idle, LoadState.Loading -> LoadState.Loading
            }
        }.distinctUntilChanged()

    override suspend fun refresh(game: String): AppResult<ImmutableList<Room>, AppError> {
        if (!GameID.isValid(game)) return AppResult.failure(gone)
        return listLoads.run(game) {
            begin(game)
            // For a list the order of the service is no order at all.
            val answer =
                when (val answer = api.list("games/$game/rooms") { it.room() }) {
                    is AppResult.Success -> AppResult.success(arranged(answer.value))
                    is AppResult.Failure -> answer
                }
            pace.heard(answer)
            finish(game, answer)
            answer
        }
    }

    /** One question for all games on screen, as far as the directory can answer it. */
    private suspend fun readAll(games: Set<String>) = coroutineScope {
        val (links, store) = games.partition(GameID::isLink)
        // The directory only knows the Store.
        val alone = links + if (store.size == 1) store else emptyList()
        alone.forEach { launch { refresh(it) } }
        if (store.size > 1) store.chunked(GameLimits.directoryGames).forEach { part -> launch { readTogether(part) } }
    }

    private suspend fun readTogether(games: List<String>) {
        games.forEach(::begin)
        when (val answer = ask(games)) {
            is AppResult.Success -> {
                if (!answer.value.hasAll) coroutineScope { games.forEach { launch { refresh(it) } } }
            }

            is AppResult.Failure -> {
                // An older server has no directory.
                if (answer.error.isNotFound) return coroutineScope { games.forEach { launch { refresh(it) } } }
                games.forEach { finish(it, answer) }
            }
        }
    }

    /** Asks the directory and shows its answer everywhere, unless it is cut off. */
    private suspend fun ask(games: List<String>): AppResult<Directory, AppError> {
        var rows = 0
        val answer =
            api.list("games/rooms/directory", "games" to games.joinToString(",")) { row ->
                // Rows that can not be read count too.
                rows++
                row.roomEntry()
            }
        pace.heard(answer)
        return answer.map { entries ->
            val hasAll = rows < DIRECTORY_ROWS
            val rooms = entries.groupBy({ it.game }, { it.room })
            if (hasAll) games.forEach { finish(it, AppResult.success(arranged(rooms[it].orEmpty()))) }
            Directory(entries, hasAll)
        }
    }

    private class Directory(
        val entries: List<RoomEntry>,
        val hasAll: Boolean,
    )

    override suspend fun directory(
        games: List<String>,
        isRefresh: Boolean,
    ): AppResult<ImmutableList<RoomEntry>?, AppError> {
        if (isRefresh && !pace.isOpen) return AppResult.success(null)
        val asked = games.filter { GameID.isValid(it) && !GameID.isLink(it) }.distinct().take(GameLimits.directoryGames)
        if (asked.isEmpty()) return AppResult.success(emptyList<RoomEntry>().toImmutableList())
        return when (val answer = ask(asked)) {
            is AppResult.Success -> AppResult.success(answer.value.entries.toImmutableList())
            is AppResult.Failure -> if (isRefresh && answer.error.status == 429) AppResult.success(null) else answer
        }
    }

    private fun arranged(rooms: List<Room>): ImmutableList<Room> = rooms.sortedWith(roomOrder).toImmutableList()

    private fun begin(game: String) = lists.update { known ->
        val old = known[game] ?: Known()
        known.put(game, old.copy(state = old.state.begin()))
    }

    private fun finish(
        game: String,
        answer: AppResult<ImmutableList<Room>, AppError>,
    ) {
        lists.update { known ->
            val old = known[game] ?: Known()
            // A game that left the Store has no rooms to show any more.
            val isGone = answer is AppResult.Failure && answer.error.isNotFound
            known.put(game, Known((if (isGone) LoadState.Loading else old.state).finish(answer), book.now()))
        }
        // The card of the game shows the same numbers as the list below it.
        if (answer is AppResult.Success) {
            book.note(game, GameBook.Field.Rooms) {
                it.copy(publicRooms = answer.value.size, playersOnline = answer.value.sumOf(Room::playing))
            }
        }
    }

    private fun RoomPace.heard(answer: AppResult<*, AppError>) = when {
        answer is AppResult.Success -> answered()
        answer is AppResult.Failure && answer.error.status == 429 -> refused(answer.error.retryAfter)
        else -> Unit
    }

    private fun <T> LoadState<T>?.orLoading(): LoadState<T> = if (this == null || this == LoadState.Idle) LoadState.Loading else this

    // One room

    override suspend fun check(
        game: Game,
        room: String,
    ): RoomCheck {
        if (!GameID.isRoom(room)) return RoomCheck.Failed(RoomProblem.Gone)
        val answer = look(game, room)
        // The game has a new release. Its rooms moved with it.
        if (answer is AppResult.Failure && answer.error.status == 409) {
            val fresh = games.load(game.id)
            if (fresh is AppResult.Success && fresh.value.version != game.version) return look(fresh.value, room).toCheck()
        }
        return answer.toCheck()
    }

    private suspend fun look(
        game: Game,
        room: String,
    ): AppResult<RoomDetails, AppError> = door.look(game.id, game.version, room, member)

    private fun AppResult<RoomDetails, AppError>.toCheck(): RoomCheck = when (this) {
        is AppResult.Success -> RoomCheck.Found(value)
        is AppResult.Failure -> RoomCheck.Failed(problem(error), error)
    }

    private fun problem(error: AppError): RoomProblem = when {
        error.refusal?.code == "account_required" -> RoomProblem.NeedsAccount
        error.refusal?.code == "unavailable" || error.isNotFound -> RoomProblem.Gone
        error.status == 429 -> RoomProblem.TooOften
        error.isOffline -> RoomProblem.Offline
        else -> RoomProblem.Unreachable
    }

    // The room somebody is in

    private data class Seen(
        val room: ProfileRoom?,
        val readAt: Long,
    )

    private val presence = MutableStateFlow<PersistentMap<String, Seen>>(persistentMapOf())
    private val people =
        Watch<String>(
            scope = scope,
            every = PRESENCE,
            pace = pace,
            age = { member -> presence.value[member]?.let { book.now() - it.readAt } },
            load = { members -> coroutineScope { members.forEach { launch { readPresence(it) } } } },
        )

    override fun liveRoomOf(member: String): Flow<ProfileRoom?> =
        people.keepFresh(member, presence.map { it[member]?.room }.distinctUntilChanged())

    /** Everything that fails means that there is nothing to show. */
    private suspend fun readPresence(member: String) {
        // No room is a good answer here, and it comes without an object.
        val answer = api.answer(ApiRequest.get("users/$member/room"))
        pace.heard(answer)
        val status = (answer as? AppResult.Failure)?.error?.status
        presence.update { known ->
            val room =
                when {
                    answer is AppResult.Success -> profileRoom(answer.value.data as? JsonObject)
                    // A lost answer keeps the card for one more round, a refusal takes it away.
                    status != null && status in 400..499 && status != 429 -> null
                    else -> known[member]?.room
                }
            known.put(member, Seen(room, book.now()))
        }
    }

    private fun profileRoom(json: JsonObject?): ProfileRoom? = try {
        json?.let { JsonRow(it).profileRoom() }
    } catch (_: IllegalArgumentException) {
        null
    }

    // Opening and looking after rooms

    override suspend fun benefits(game: String): AppResult<RoomBenefits, AppError> =
        api.get("games/$game/rooms/benefits") { it.roomBenefits() }

    override suspend fun prepare(
        game: String,
        options: RoomOptions,
    ): AppResult<PreparedRoom, AppError> {
        val answer = reserve(game, options)
        if (answer is AppResult.Success) {
            val room = answer.value.roomId
            // The seat is held from now on, even if this app ends before the host sits in it.
            remember(OpenedRoom(room, game, options.name, wallClock()))
            options.code?.let { keepCode(room, it) }
        }
        return answer
    }

    private suspend fun reserve(
        game: String,
        options: RoomOptions,
    ): AppResult<PreparedRoom, AppError> {
        val answer = api.post("games/$game/rooms", options.json()) { it.preparedRoom() }
        // Older servers refuse a field they do not know before they do anything else. There the
        // seat gets its usual label. A name that is not allowed has a code of its own.
        val isUnknownField = answer is AppResult.Failure && answer.error.refusal?.code == "validation_failed"
        return if (isUnknownField && options.guestName != null) reserve(game, options.copy(guestName = null)) else answer
    }

    override suspend fun cancelQueue(game: String): EmptyResult<AppError> = api.post("games/$game/rooms/queue/cancel", jsonBody())

    override suspend fun roster(
        game: String,
        room: String,
    ): AppResult<RoomRoster, AppError> = api.get("games/$game/rooms/$room") { it.roomRoster() }

    override suspend fun end(
        game: String,
        room: String,
    ): EmptyResult<AppError> {
        val answer = api.post("games/$game/rooms/$room/control", jsonBody("action" to jsonBody("type" to "end")))
        // Said about a closed room, and also about one that this login has no seat in.
        val isEnded =
            answer is AppResult.Success ||
                (answer is AppResult.Failure && problem(answer.error) == RoomProblem.Gone && isGone(game, room))
        if (!isEnded) return answer
        forget(room)
        return AppResult.success(Unit)
    }

    private suspend fun isGone(
        game: String,
        room: String,
    ): Boolean {
        val card =
            book[game] ?: when (val answer = games.load(game)) {
                is AppResult.Success -> answer.value
                // Without its game nobody can enter the room any more.
                is AppResult.Failure -> return answer.error.isNotFound
            }
        val check = check(card, room)
        return check is RoomCheck.Failed && check.problem == RoomProblem.Gone
    }

    // Rooms this app opened

    private val own = AccountList(store, "openedRooms", { it.json() }) { it.openedRoom() }

    init {
        own.follow(session, scope) { rooms -> rooms.filter { wallClock() - it.openedAt < OLDEST }.take(MOST) }
    }

    override val opened: StateFlow<ImmutableList<OpenedRoom>> = own.items

    override fun remember(room: OpenedRoom) = own.change { rooms -> (listOf(room) + rooms.filter { it.id != room.id }).take(MOST) }

    override fun forget(room: String) {
        own.change { rooms -> rooms.filter { it.id != room } }
        codes.update { it.remove(room) }
    }

    override suspend fun checkOpened(): ImmutableList<OpenedRoom> {
        coroutineScope {
            opened.value.map { room -> async { room.id.takeIf { isGone(room.game, room.id) } } }.awaitAll()
        }.filterNotNull().forEach(::forget)
        return opened.value
    }

    private val codes = MutableStateFlow<PersistentMap<String, String>>(persistentMapOf())

    override fun code(room: String): String? = codes.value[room]

    override fun keepCode(
        room: String,
        code: String,
    ) = codes.update { it.put(room, code) }

    /** The end of a login. */
    suspend fun clear() {
        listLoads.clear()
        door.clear()
        lists.value = persistentMapOf()
        presence.value = persistentMapOf()
        codes.value = persistentMapOf()
    }

    private companion object {
        val gone: AppError = AppError.Network.ClientError(404)
        val PRESENCE = 15.seconds

        /** The directory never sends more, so with this many some may be missing. */
        const val DIRECTORY_ROWS = 100
        const val MOST = 12

        /** Rooms on Free end after two hours, others go on for as long as somebody plays. */
        val OLDEST = 7.days
    }
}

private fun OpenedRoom.json() = jsonBody("id" to id, "game" to game, "name" to name, "opened_at" to openedAt.toString())

private fun JsonRow.openedRoom() = OpenedRoom(
    id = string("id") ?: missing("id"),
    game = string("game") ?: missing("game"),
    name = string("name").orEmpty(),
    openedAt = date("opened_at") ?: missing("opened_at"),
)
