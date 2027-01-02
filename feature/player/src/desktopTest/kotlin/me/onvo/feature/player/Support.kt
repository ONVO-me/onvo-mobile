package me.onvo.feature.player

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePackage
import me.onvo.domain.play.PlayActivityApi
import me.onvo.domain.rooms.Room
import me.onvo.feature.player.host.GameDocument
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostFactory
import me.onvo.feature.player.service.OngoingRoom
import me.onvo.feature.player.service.QuietPlaySystem
import me.onvo.feature.player.service.RoomNews
import me.onvo.feature.player.session.MemoryPreferences
import me.onvo.feature.player.session.PlayAccount
import me.onvo.feature.player.session.PlayCatalog
import me.onvo.feature.player.session.PlayEngine
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayFailureException
import me.onvo.feature.player.session.PlayLaunch
import me.onvo.feature.player.session.PlayLauncher
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayTime
import me.onvo.feature.player.session.toPlayGame
import me.onvo.feature.player.voice.UnavailableVoiceTransport
import me.onvo.platform.system.Haptics
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.contract.RoomWait
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.RawJSON
import me.onvo.play.network.GuestPass
import me.onvo.play.session.GameSession

/** Runs [body] with a clock that only moves when the test says so. */
fun playTest(body: (Clockwork) -> Unit) {
    val clock = Clockwork()
    try {
        body(clock)
    } finally {
        clock.scope.cancel()
    }
}

/**
 * The main thread and the time of a test. The engine works on real threads, and what it sends
 * here waits until the test lets the main thread go on, as in the app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Clockwork {
    private val scheduler = TestCoroutineScheduler()
    val scope = CoroutineScope(SupervisorJob() + MainThread(StandardTestDispatcher(scheduler)))
    val time = PlayTime(now = { START + scheduler.currentTime }, sleep = { delay(it) }, monotonicMs = { scheduler.currentTime })

    /** Everything that is ready has happened. */
    fun settle() = scheduler.runCurrent()

    fun pass(seconds: Int) {
        scheduler.advanceTimeBy(seconds * 1000L)
        scheduler.runCurrent()
    }

    fun inSeconds(seconds: Int): Double = (time.now() + seconds * 1000L).toDouble()

    /** Waits for the threads of the engine, in real time. */
    fun eventually(
        what: String,
        condition: () -> Boolean,
    ) {
        val end = System.nanoTime() + 20_000_000_000L
        while (true) {
            settle()
            if (condition()) return
            if (System.nanoTime() > end) throw AssertionError("It did not happen: $what")
            Thread.sleep(2)
        }
    }

    /** The answer of something that suspends. [seconds] may pass meanwhile. */
    fun <T> answer(
        seconds: Int = 0,
        work: suspend () -> T,
    ): T {
        val answer = scope.async { work() }
        pass(seconds)
        eventually("the answer") { answer.isCompleted }
        return answer.getCompleted()
    }

    private companion object {
        const val START = 1_800_000_000_000L
    }
}

/** Like `Dispatchers.Main.immediate`: at once on its own thread, and in turn from every other one. */
@OptIn(InternalCoroutinesApi::class)
private class MainThread(
    private val queue: CoroutineDispatcher,
) : CoroutineDispatcher(),
    Delay by (queue as Delay) {
    private val thread = Thread.currentThread()

    override fun isDispatchNeeded(context: CoroutineContext) = Thread.currentThread() !== thread

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) = queue.dispatch(context, block)
}

object TestRoom {
    val people = listOf(RoomMember("ana"), RoomMember("ben"), RoomMember("cleo"))

    fun listing() = RoomListing(id = "room", name = "Treehouse", capacity = 4, occupied = 3, playing = 3)

    fun snapshot(
        me: String = "ana",
        host: String = "ana",
        members: List<RoomMember> = people,
        status: RoomSnapshot.Status = RoomSnapshot.Status.Connected,
        policy: RoomPolicy? = null,
        listing: RoomListing = listing(),
    ) = RoomSnapshot(listing = listing, hostID = host, members = members, selfID = me, status = status, policy = policy)
}

fun testGame(
    id: String = "moss",
    online: Boolean = true,
    version: Int = 3,
) = Game(
    id = id,
    version = version,
    sha256 = "ab",
    manifest = GameManifest(title = "Moss", online = online, capacity = 4),
    creator = "maker",
    creatorProfile = GameCreator(id = "1"),
)

object SilentHaptics : Haptics {
    override fun light() = Unit

    override fun medium() = Unit

    override fun heavy() = Unit

    override fun selection() = Unit

    override fun success() = Unit

    override fun warning() = Unit

    override fun error() = Unit
}

class TestAccount(
    var id: String? = "member",
) : PlayAccount {
    override val changes = MutableSharedFlow<Unit>()

    override suspend fun accountID() = id

    override suspend fun sessionID() = id?.let { "session-$it" }

    override suspend fun accessToken() = id?.let { "token" }

    override suspend fun refreshAccessToken() = accessToken()

    override val guestPass = GuestPass(load = { null }, save = {})
}

class TestCatalog(
    vararg games: Game = arrayOf(testGame()),
) : PlayCatalog {
    val games = games.associateBy { it.id }
    var played = 0
    var rooms = mapOf<String, Room>()

    override fun known(gameId: String) = games[gameId]

    override suspend fun card(
        gameId: String,
        fresh: Boolean,
    ) = games[gameId]?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Local.NotFound())

    override suspend fun preview(
        gameId: String,
        version: Int,
    ) = card(gameId, fresh = true)

    override suspend fun files(
        gameId: String,
        previewVersion: Int?,
    ): AppResult<GamePackage, AppError> = AppResult.failure(AppError.Network.NoConnection())

    override suspend fun room(
        gameId: String,
        roomId: String,
    ) = rooms[roomId]?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Local.NotFound())

    override suspend fun recordPlay(
        gameId: String,
        version: Int,
    ) {
        played++
    }

    override fun releases(gameId: String): Flow<ReleaseNotice> = emptyFlow()
}

class TestDocument : GameDocument {
    var isClosed = false

    override fun close() {
        isClosed = true
    }
}

/** A page that answers at once, like a small game does. */
class TestHost(
    private val session: GameSession,
    private val starts: Boolean,
) : GameHost {
    override var onStop: (() -> Unit)? = null
    override var presence = GameHost.Presence.Covered
    override var isAsleep = false
    var loads = 0
    var isTornDown = false
    var document: GameDocument? = null
    override val hasPage get() = document != null

    override fun load(document: GameDocument) {
        this.document = document
        loads += 1
        if (!starts) return
        session.pageConnected()
        session.receive("""{"type":"ready","hasLook":false,"graphics":[]}""", gesture = false)
    }

    /** The system took the memory of the page. */
    fun die() {
        document = null
        session.pageLost()
        onStop?.invoke()
    }

    override fun unload() {
        document?.close()
        document = null
    }

    override fun tearDown() {
        unload()
        isTornDown = true
    }
}

class TestHosts : GameHostFactory {
    var starts = true
    var warmUps = 0
    val made = mutableListOf<TestHost>()

    override fun create(session: GameSession) = TestHost(session, starts).also { made += it }

    override fun warmUp() {
        warmUps += 1
    }
}

private object NoDocuments : DocumentStore {
    override suspend fun list(): List<DocumentMeta> = emptyList()

    override suspend fun get(key: String): StoredDocument? = null

    override suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta = throw PlayError("offline")

    override suspend fun delete(
        key: String,
        revision: String,
    ) = Unit
}

class TestSave : SoloSaveStore {
    var saved: RawJSON? = null

    override suspend fun load() = saved

    override suspend fun store(save: RawJSON) {
        saved = save
    }

    override suspend fun clear() {
        saved = null
    }
}

class TestLink(
    var room: RoomSnapshot,
) : RoomLink {
    val commands = mutableListOf<RoomCommand>()
    var refusal: PlayError? = null

    @Volatile var hasLeft = false

    @Volatile var reconnects = 0
    private val output = Channel<RoomEvent>(Channel.UNLIMITED)
    override val id get() = room.id
    override val events = output.receiveAsFlow()

    fun change(new: RoomSnapshot) {
        room = new
        output.trySend(RoomEvent.Snapshot(new))
    }

    /** The service took the seat away. */
    fun end(reason: String) = change(room.copy(status = RoomSnapshot.Status.Closed, reason = reason))

    override suspend fun snapshot() = room

    override suspend fun perform(command: RoomCommand) {
        commands += command
        refusal?.let { throw it }
    }

    override suspend fun chat(
        text: String,
        to: RoomChatTarget,
    ) = Unit

    override suspend fun send(
        name: String,
        data: RawJSON,
        to: String?,
    ) = Unit

    override suspend fun setState(
        state: RawJSON,
        expecting: Int?,
    ) = Unit

    override suspend fun signal(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ) = true

    override suspend fun sync(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ) = true

    override suspend fun documents(collection: String): DocumentStore = NoDocuments

    override suspend fun voiceAccess(): RoomVoiceAccess = throw PlayError("voice_unavailable")

    override suspend fun reconnectNow() {
        reconnects += 1
    }

    override suspend fun leave() {
        hasLeft = true
        output.close()
    }
}

class TestService(
    override val hasAccount: Boolean,
) : PlayService {
    override val accountDocuments: DocumentStore? = null
    override val sharedDocuments: DocumentStore? = null

    /** What the last try to join sent. */
    var joined: RoomJoinOptions? = null
    var entrance: suspend (id: String, progress: (RoomWait) -> Unit) -> RoomLink = { _, _ -> throw PlayError("unavailable") }

    override suspend fun me(): RoomPerson = throw PlayError("offline")

    override suspend fun people(room: String): List<RoomSeatProfile> = emptyList()

    override suspend fun rooms(): List<RoomListing> = emptyList()

    override suspend fun benefits(): RoomBenefits = throw PlayError("offline")

    override suspend fun info(room: String): RoomListing = throw PlayError("unavailable")

    override suspend fun create(
        options: RoomOptions,
        progress: (RoomWait) -> Unit,
    ) = entrance("new", progress)

    override suspend fun join(
        room: String,
        options: RoomJoinOptions,
        progress: (RoomWait) -> Unit,
    ): RoomLink {
        joined = options
        return entrance(room, progress)
    }
}

class TestLauncher : PlayLauncher {
    val service = TestService(hasAccount = true)
    val save = TestSave()
    var failure: PlayFailure? = null
    var launches = 0
    val prefetched = mutableListOf<String>()

    /** Null lets the game start at once. */
    var download: CompletableDeferred<Unit>? = null

    override suspend fun launch(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
        isSignedIn: Boolean,
        onResolved: suspend (Game) -> Unit,
        progress: (Double) -> Unit,
    ): PlayLaunch {
        launches += 1
        onResolved(card ?: testGame(gameId))
        download?.await()
        failure?.let { throw PlayFailureException(it) }
        stored += gameId
        return PlayLaunch(card ?: testGame(gameId), TestDocument(), isOffline = false)
    }

    override suspend fun document(
        game: Game,
        isPreview: Boolean,
    ) = TestDocument()

    override fun engine(
        game: Game,
        isPreview: Boolean,
        sessionID: String?,
        accountID: String?,
    ): PlayEngine {
        val target: PlayGame = game.toPlayGame(isPreview)
        return PlayEngine(target, GameSession(target, service, NoDocuments, save), service)
    }

    override suspend fun prefetch(game: Game) {
        prefetched += game.id
        stored += game.id
    }

    val stored = mutableSetOf<String>()

    /** How often the files are still in use. */
    var inUse = 0

    override suspend fun size(game: Game) = if (game.id in stored) 2048L else null

    override suspend fun remove(game: Game): Boolean {
        if (inUse > 0) {
            inUse -= 1
            return false
        }
        return stored.remove(game.id)
    }
}

class TestSystem : QuietPlaySystem() {
    override val networkChanges = MutableSharedFlow<Unit>()
    override val memoryPressure = MutableSharedFlow<Unit>()
    override val taskRemoved = MutableSharedFlow<Unit>()
    override var allowsPrefetch = true
    var room: OngoingRoom? = null
    val news = mutableListOf<RoomNews>()

    override fun showRoom(room: OngoingRoom?) {
        this.room = room
    }

    override fun tell(
        news: RoomNews,
        gameId: String,
        gameTitle: String,
        roomId: String?,
    ) {
        this.news += news
    }
}

/** A play center with everything around it. */
class CenterBench(
    val clock: Clockwork,
    val preferences: MemoryPreferences = MemoryPreferences(),
    val catalog: TestCatalog = TestCatalog(testGame(), testGame("fern")),
    activity: PlayActivityApi? = null,
) {
    val launcher = TestLauncher()
    val hosts = TestHosts()
    val account = TestAccount()
    val system = TestSystem()
    val parts =
        PlayParts(
            launcher = launcher,
            hosts = hosts,
            account = account,
            catalog = catalog,
            system = system,
            haptics = SilentHaptics,
            preferences = preferences,
            transport = { UnavailableVoiceTransport() },
            time = clock.time,
            activity = activity,
        )
    val center = PlayCenterImpl(parts, clock.scope)

    init {
        clock.settle()
    }

    /** Makes the service open the door to [link]. */
    fun open(link: TestLink) {
        launcher.service.entrance = { _, _ -> link }
    }

    fun emit(flow: MutableSharedFlow<Unit>) {
        clock.scope.launch { flow.emit(Unit) }
        clock.settle()
    }
}
