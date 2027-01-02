package me.onvo.play.session

import kotlin.time.DurationUnit
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PersonalLinkPort
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomMove
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.contract.SessionEvent
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.json.RawJSON

/**
 * The trusted side of a running game. It owns the solo save, the room and every rule about what
 * the page may ask for. The page is untrusted: whatever arrives from it is checked, limited and
 * tied to the session it was sent in.
 *
 * Everything may be called from any thread. Calls that do not suspend take effect in the order
 * they were made. All work happens one step at a time on a thread of the session, so the main
 * thread never parses a message. Whoever opens a session has to [close] it.
 */
class GameSession internal constructor(
    internal val game: PlayGame,
    internal val service: PlayService?,
    device: DocumentStore,
    internal val soloStore: SoloSaveStore,
    private val dispatcher: CoroutineDispatcher,
    /** Milliseconds from any fixed point. */
    internal val now: () -> Double,
    internal val makeID: () -> String,
) {
    /**
     * @param service null when the game plays offline only.
     * @param device documents for guests, previews and signed-out players.
     */
    constructor(game: PlayGame, service: PlayService?, device: DocumentStore, solo: SoloSaveStore) : this(
        game = game,
        service = service,
        device = device,
        soloStore = solo,
        dispatcher = Dispatchers.Default.limitedParallelism(1),
        now = monotonicMilliseconds(),
        makeID = ::newID,
    )

    /** The life of one document in the web view. */
    internal enum class Page {
        None,

        /** It has its view, and its code is starting. */
        Starting,
        Running,
        Failed,
    }

    // One coroutine at a time, in the order they were launched. Nothing here ever cancels it: it
    // is empty once `close` is done and the last calls have ended.
    internal val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val inbox = PageInbox()
    internal val outbox = PageOutbox()
    private val output = Channel<SessionEvent>(Channel.UNLIMITED)
    internal var isClosed = false

    /** What happened, for the app. Made for one collector, and ends with [close]. */
    val events: Flow<SessionEvent> = output.receiveAsFlow()

    // The page
    internal var pageNumber = 0
    internal var pageState = Page.None
    internal val limits = PageLimits()
    internal val documents = PageDocuments(game, service, device)
    internal var hasLook = false
    internal var graphicsNames: List<String> = emptyList()
    internal var viewport: GameViewport? = null
    internal var isFocused: Boolean? = null
    internal var isSoundOn: Boolean? = null
    internal var look: Pair<Double, Double>? = null
    internal var graphics: Map<String, GraphicsValue> = emptyMap()

    /** What the page heard last, so that it hears of each change once. */
    internal val told = mutableMapOf<PageOutbox.Kind, RawJSON>()

    // Playing alone
    internal val soloLoading: Deferred<RawJSON?> = scope.async { soloStore.load() }
    internal var isSoloLoaded = false
    internal var soloSave: RawJSON? = null
    internal var soloVersion = 0
    internal val soloSeat = makeID()
    internal var unwritten: SoloChange? = null
    internal var writing: Job? = null
    internal var leaveReason: String? = null

    /** How the player showed up last. Before the first room that is as whoever opened the game. */
    internal var playsOpenly = service?.hasAccount == true
    internal var nickname: String? = null

    /** The personal link this game runs for. Null in every game that is not interactive. */
    internal var personalLink: PersonalLinkPort? = null

    // The room

    /**
     * Changes whenever the game moves between solo and a room. Messages carry it, so a late one
     * cannot act on the wrong world.
     */
    internal var sessionID = makeID()
    internal var link: RoomLink? = null
    /** The seat in a room that went on with another game, until it is taken along. */
    internal var movedLink: RoomLink? = null
    internal var room: RoomSnapshot? = null
    internal var roomEvents: Job? = null
    internal var entry: RoomEntry? = null

    /** Set while the stream may still hold snapshots from before the one the game started with. */
    internal var isCatchingUp = false

    /** The newest version of the room's world that was followed, also when it went back since. */
    internal var newestVersion = 0

    /** Answers that wait until the game has the world they are about. */
    internal val waitingForWorld = mutableListOf<WorldWait>()

    private val closing = scope.launch(start = CoroutineStart.LAZY) { end() }

    // Page

    /**
     * A message from the page, in the order it was sent.
     * @param gesture the page had a recent touch when it sent this.
     */
    fun receive(
        message: String,
        gesture: Boolean,
    ) {
        val admitted = inbox.admit(message, gesture) ?: return
        scope.launch {
            inbox.took(admitted)
            handle(admitted)
        }
    }

    /** The document is loaded and its port is connected. Sends the first view, which mounts the game. */
    fun pageConnected() {
        val number = inbox.startPage()
        scope.launch {
            if (isClosed) return@launch
            replacePage(number, Page.Starting)
            loadSolo()
            if (number == pageNumber) sendView()
        }
    }

    /** The document went away or is about to be replaced. The room stays; the next page gets a fresh view. */
    fun pageLost() {
        val number = inbox.startPage()
        scope.launch { replacePage(number, Page.None) }
    }

    private fun replacePage(
        number: Int,
        state: Page,
    ) {
        pageNumber = number
        pageState = state
        outbox.clear()
        told.clear()
    }

    /** While suspended, the newest view and positions are kept and events are held up to a limit. */
    fun setPageSuspended(suspended: Boolean) {
        scope.launch { outbox.setSuspended(suspended) }
    }

    fun setViewport(viewport: GameViewport) {
        scope.launch {
            this@GameSession.viewport = viewport
            tell(PageMessage.viewport(viewport))
        }
    }

    fun setFocus(active: Boolean) {
        scope.launch {
            isFocused = active
            tell(PageMessage.focus(active))
        }
    }

    fun setSound(enabled: Boolean) {
        scope.launch {
            isSoundOn = enabled
            tell(PageMessage.sound(enabled))
        }
    }

    /** Camera direction, for games that report `hasLook`: 1 as designed, -1 inverted. */
    fun setLook(
        x: Double,
        y: Double,
    ) {
        scope.launch {
            look = x to y
            if (hasLook) tell(PageMessage.look(x, y))
        }
    }

    fun setGraphics(settings: Map<String, GraphicsValue>) {
        scope.launch {
            graphics = settings
            tellGraphics()
        }
    }

    /**
     * Before the page starts: it builds `game.instance` from the first view it gets. Afterwards only the role
     * for the next page changes, as when a link was just created.
     */
    suspend fun setPersonalLink(port: PersonalLinkPort?) = withContext(dispatcher) {
        personalLink = port
    }

    // Playing alone

    suspend fun hasSoloSave(): Boolean = withContext(dispatcher) {
        loadSolo()
        soloSave != null
    }

    /**
     * Starts the game's own save over. Does nothing in a room. The running page is not told and
     * can no longer save, so that it cannot bring the old progress back: load it again.
     */
    suspend fun resetSoloSave() = scope.launch { resetSolo() }.join()

    // Room

    suspend fun currentRoom(): RoomSnapshot? = withContext(dispatcher) { room }

    /** Returns when the try is over. [events] tell how it went. Cancelling the caller gives up. */
    suspend fun createRoom(options: RoomOptions) = enter(creating = true) { service, progress -> service.create(options, progress) }

    /** Returns when the try is over. [events] tell how it went. Cancelling the caller gives up. */
    suspend fun joinRoom(
        id: String,
        options: RoomJoinOptions,
    ) = enter(creating = false) { service, progress -> service.join(id, options, progress) }

    /** Starts in a room that came here from another game. Returns false if unusable (and leaves it). */
    suspend fun take(arrived: RoomLink): Boolean = withContext(dispatcher) { takeRoom(arrived) }

    /** Takes everybody to another game. The room then ends here with `game_changed`. */
    suspend fun switchGame(game: String) = currentLink().switchGame(game)

    /** After `game_changed`: the room in its new game, for a session of that game. */
    suspend fun followRoom(): RoomMove {
        val moved = withContext(dispatcher) { movedLink } ?: throw PlayError.offline
        return moved.follow()
    }

    private suspend fun enter(
        creating: Boolean,
        call: EntryCall,
    ) = withContext(dispatcher) {
        val entry = startEntry(creating, call) ?: return@withContext
        try {
            entry.join()
        } finally {
            // Only a caller that was cancelled finds it still running.
            if (entry.isActive) {
                entry.cancel()
                endEntry(entry)
            }
        }
    }

    fun cancelEntry() {
        scope.launch { giveUpEntry() }
    }

    /** Goes on when the caller is cancelled: nobody else would give the seat back. */
    suspend fun leaveRoom() = scope
        .launch {
            giveUpEntry()
            leave(reason = null)?.leave()
        }.join()

    /** @throws PlayError when the room refuses, or `offline` without a room. */
    suspend fun perform(command: RoomCommand) = currentLink().perform(command)

    suspend fun chat(
        text: String,
        target: RoomChatTarget,
        reply: String? = null,
    ) = currentLink().chat(text, target, reply)

    suspend fun react(
        emoji: String?,
        message: String,
        target: RoomChatTarget,
    ) = currentLink().react(emoji, message, target)

    suspend fun people(): List<RoomSeatProfile> = currentLink().people()

    suspend fun voiceAccess(): RoomVoiceAccess = currentLink().voiceAccess()

    /** The network changed or the app came back: a waiting reconnect tries at once. */
    suspend fun reconnectNow() {
        withContext(dispatcher) { link }?.reconnectNow()
    }

    private suspend fun currentLink(): RoomLink = withContext(dispatcher) { link } ?: throw PlayError("offline")

    // End

    /**
     * Leaves the room, ends the page and [events], and refuses everything after that. Returns when the save
     * is written and the room knows. Goes on when the caller is cancelled.
     */
    suspend fun close() {
        closing.start()
        closing.join()
    }

    private suspend fun end() {
        isClosed = true
        inbox.finish()
        replacePage(inbox.startPage(), Page.None)
        outbox.finish()
        entry?.cancel()
        entry = null
        val departing = leave(reason = null)
        output.close()
        writing?.join()
        departing?.leave()
    }

    internal fun report(event: SessionEvent) {
        output.trySend(event)
    }

    private companion object {
        fun monotonicMilliseconds(): () -> Double {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().toDouble(DurationUnit.MILLISECONDS) }
        }

        @OptIn(ExperimentalUuidApi::class)
        fun newID() = Uuid.random().toString()
    }
}
