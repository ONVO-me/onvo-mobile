package me.onvo.play.session

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCollection
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.contract.RoomWait
import me.onvo.play.contract.SessionEvent
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON

fun json(text: String) = RawJSON.trusted(text)

/** Lets calls pass, or holds them until they are released. */
class Gate {
    private var closed: CompletableDeferred<Unit>? = null

    fun hold() {
        closed = CompletableDeferred()
    }

    fun release() {
        closed?.complete(Unit)
        closed = null
    }

    suspend fun pass() {
        closed?.await()
    }
}

/** A room that records what it is asked and says what the test wants. */
class FakeRoom(
    var room: RoomSnapshot,
    val documents: FakeDocuments = FakeDocuments("room"),
) : RoomLink {
    val calls = mutableListOf<String>()

    /** The answer to the next commands. Null accepts them. */
    var refusal: Exception? = null

    /** While held, commands wait for their answer. */
    val gate = Gate()

    /** What the room does with a new world before it answers. */
    var onSetState: (FakeRoom) -> Unit = {}
    var hasLeft = false
        private set
    private val output = Channel<RoomEvent>(Channel.UNLIMITED)

    override val id get() = room.id
    override val events: Flow<RoomEvent> = output.receiveAsFlow()

    fun say(event: RoomEvent) {
        output.trySend(event)
    }

    fun change(edit: (RoomSnapshot) -> RoomSnapshot) {
        room = edit(room)
        say(RoomEvent.Snapshot(room))
    }

    private suspend fun record(call: String) {
        calls += call
        gate.pass()
        refusal?.let { throw it }
    }

    override suspend fun snapshot() = room

    override suspend fun perform(command: RoomCommand) = record("perform $command")

    override suspend fun chat(
        text: String,
        to: RoomChatTarget,
    ) = record("chat $text")

    override suspend fun send(
        name: String,
        data: RawJSON,
        to: String?,
    ) = record("send $name $data ${to ?: "-"}")

    override suspend fun setState(
        state: RawJSON,
        expecting: Int?,
    ) {
        record("state $state ${expecting ?: "-"}")
        onSetState(this)
    }

    override suspend fun signal(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ): Boolean {
        record("signal $name $data${if (toGroup) " group" else ""}")
        return true
    }

    override suspend fun sync(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ): Boolean {
        record("sync $name $data${if (toGroup) " group" else ""}")
        return true
    }

    override suspend fun documents(collection: String): DocumentStore = documents

    override suspend fun voiceAccess(): RoomVoiceAccess = throw PlayError("voice_unavailable")

    override suspend fun reconnectNow() = record("reconnect")

    override suspend fun leave() {
        calls += "leave"
        gate.pass()
        hasLeft = true
    }
}

/** Documents that answer with fixed data, or fail, or wait. */
class FakeDocuments(
    private val name: String,
) : DocumentStore {
    val calls = mutableListOf<String>()
    var failure: Exception? = null
    val gate = Gate()

    private suspend fun record(call: String) {
        calls += "$name $call"
        gate.pass()
        failure?.let { throw it }
    }

    override suspend fun list(): List<DocumentMeta> {
        record("list")
        return listOf(Meta)
    }

    override suspend fun get(key: String): StoredDocument? {
        record("get $key")
        return if (key == "map") StoredDocument(Meta, RawJSON.Null) else null
    }

    override suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta {
        record("set $key $value ${revision ?: "new"}")
        return Meta
    }

    override suspend fun delete(
        key: String,
        revision: String,
    ) = record("delete $key")

    companion object {
        const val Revision = "308996c1-67b6-487a-bed3-f2bc676182c1"
        val Meta = DocumentMeta(key = "map", revision = Revision, bytes = 1, updatedAt = "now")
    }
}

class FakeSolo(
    var saved: RawJSON?,
) : SoloSaveStore {
    val writes = mutableListOf<String>()
    val gate = Gate()

    override suspend fun load() = saved

    override suspend fun store(save: RawJSON) {
        gate.pass()
        saved = save
        writes += save.text
    }

    override suspend fun clear() {
        gate.pass()
        saved = null
        writes += "clear"
    }
}

class FakeService(
    override val hasAccount: Boolean = true,
    var entrance: suspend (progress: (RoomWait) -> Unit) -> RoomLink = { throw PlayError("unavailable") },
) : PlayService {
    val account = FakeDocuments("account")
    val shared = FakeDocuments("shared")

    override val accountDocuments: DocumentStore? get() = account.takeIf { hasAccount }
    override val sharedDocuments: DocumentStore get() = shared

    override suspend fun me(): RoomPerson = throw PlayError("offline")

    override suspend fun people(room: String): List<RoomSeatProfile> = emptyList()

    override suspend fun rooms(): List<RoomListing> = emptyList()

    override suspend fun benefits(): RoomBenefits = throw PlayError("offline")

    override suspend fun info(room: String): RoomListing = throw PlayError("offline")

    override suspend fun create(
        options: RoomOptions,
        progress: (RoomWait) -> Unit,
    ) = entrance(progress)

    override suspend fun join(
        room: String,
        options: RoomJoinOptions,
        progress: (RoomWait) -> Unit,
    ) = entrance(progress)
}

/** Seat `me` in a room with one other player. */
fun roomFixture(
    host: String = "me",
    version: Int = 0,
    audience: RoomAudience = RoomAudience(),
) = RoomSnapshot(
    listing = RoomListing(id = "room", name = "Room", capacity = 4, occupied = 2, playing = 2),
    collections = listOf(RoomCollection("coats", RoomCollection.Writers.Player), RoomCollection("plans", RoomCollection.Writers.Group)),
    audience = audience,
    hostID = host,
    members = listOf(RoomMember("me"), RoomMember("other")),
    version = version,
    selfID = "me",
)

fun RoomSnapshot.withScope(scope: String?) = copy(audience = audience.copy(scope = scope))

fun RoomSnapshot.withOther(edit: (RoomMember) -> RoomMember) = copy(members = members.dropLast(1) + edit(members.last()))

/** A session with a page and an app that write down everything they receive, on virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionBench(
    val test: TestScope,
    game: PlayGame = PlayGame(id = "moss", title = "Moss", online = true),
    val service: FakeService? = FakeService(),
    device: DocumentStore? = null,
    save: RawJSON? = null,
    listens: Boolean = true,
) {
    val messages = mutableListOf<String>()
    val app = mutableListOf<SessionEvent>()
    val device = FakeDocuments("device")
    val solo = FakeSolo(save)

    /** The clock of the limits, in milliseconds. */
    var time = 1000.0
    private var lastID = 0

    val session =
        GameSession(
            game = game,
            service = service,
            device = device ?: this.device,
            soloStore = solo,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            now = { time },
            makeID = { "id-${++lastID}" },
        )

    init {
        if (listens) test.backgroundScope.launch { while (true) messages += session.outbox.take() ?: break }
        test.backgroundScope.launch { session.events.collect { app += it } }
    }

    /** Everything that can happen without time passing has happened. The limits start over. */
    fun settle(): List<String> {
        test.runCurrent()
        time += 1000
        return messages
    }

    fun connect(ready: String = """{"type":"ready","hasLook":false,"graphics":[]}""") {
        session.pageConnected()
        session.receive(ready, gesture = false)
        settle()
    }

    val views: List<JSONValue>
        get() = messages.map { JSONValue.parse(it) }.filter { it["type"]?.string == "view" }.mapNotNull { it["payload"] }
    val connections: List<String> get() = views.mapNotNull { it["connection"]?.string }

    fun answer(id: Int): String? {
        test.runCurrent()
        val plain = """{"type":"ack","id":$id}"""
        return messages.lastOrNull { it == plain || it.startsWith("""{"type":"ack","id":$id,""") }
    }

    /** Sends a command in the current session and returns the answer. */
    fun command(
        id: Int,
        type: String,
        payload: String?,
        extra: String = "",
    ): String? {
        post(id, type, payload, extra)
        return answer(id)
    }

    fun post(
        id: Int,
        type: String,
        payload: String?,
        extra: String = "",
    ) {
        val body = payload?.let { ""","payload":$it""" }.orEmpty()
        session.receive("""{"id":$id,"type":"$type","session":"${session.sessionID}"$body$extra}""", gesture = false)
    }

    /** Enters the room as its creator or as a guest of it. */
    fun enter(
        room: FakeRoom,
        creating: Boolean = false,
    ): Job {
        service?.entrance = { room }
        return start { if (creating) session.createRoom(RoomOptions()) else session.joinRoom("room", RoomJoinOptions()) }
    }

    /** Something the app does while everything else goes on. */
    fun start(work: suspend () -> Unit): Job = test.launch { work() }.also { settle() }
}

fun TestScope.joined(room: RoomSnapshot = roomFixture()): Pair<SessionBench, FakeRoom> {
    val bench = SessionBench(this)
    val link = FakeRoom(room)
    bench.connect()
    bench.enter(link)
    return bench to link
}

fun ack(
    id: Int,
    error: String? = null,
) = """{"type":"ack","id":$id${error?.let { ""","error":"$it"""" }.orEmpty()}}"""
