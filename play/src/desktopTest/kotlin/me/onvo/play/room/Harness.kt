package me.onvo.play.room

import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.network.HTTPRequest
import me.onvo.play.network.HTTPResponse
import me.onvo.play.network.PlayAPI
import me.onvo.play.network.PlayEndpoint
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlaySocket
import me.onvo.play.network.PlaySocketDialer
import me.onvo.play.network.PlayTime
import me.onvo.play.network.PlayTransport
import me.onvo.play.network.SocketEvent

/** Frames and answers in the form the service sends them. */
object Sample {
    const val ROOM = "0001aaaaaaaaaaaaaaaa"
    const val ME = "11111111111111111111"
    const val OTHER = "22222222222222222222"
    const val SCOPE = "5555aaaaaaaaaaaaaaaa"

    private fun member(
        id: String,
        fields: String = "",
    ): String {
        val person = """"id":"$id","country":null,"guest":false,"ownerId":"o","connected":true"""
        val flags = """"ready":false,"muted":false,"textMuted":false,"voiceMuted":false,"moderator":false"""
        return """{$person,"role":null,"permissions":[],"group":null,$flags$fields}"""
    }

    /** Fields that are given again win, as in JavaScript. */
    fun room(
        fields: String = "",
        id: String = ROOM,
        audience: String = "",
        me: String = "",
    ): String {
        val parts =
            listOf(
                """"id":"$id","name":"Room","capacity":4,"creatorCountry":"US","allowedCountries":[],"occupied":2,"playing":2""",
                """"listed":true,"requiresApproval":false,"requiresCode":false,"locked":false""",
                """"rates":{"playerHz":30,"roomHz":240,"playerEvents":40,"roomEvents":320}""",
                """"policy":{"tier":"plus","voiceIncluded":true,"audioBitrate":64000,"warningSeconds":300,"expiresAt":null}""",
                """"collections":[{"name":"coats","write":"player"},{"name":"plans","write":"group"},{"name":"x","write":"moon"}]""",
                """"members":[${member(ME, me)},${member(OTHER)}],"hostId":"$ME"""",
                """"chat":true,"voice":true,"voiceAvailable":true,"voiceRevision":3""",
                """"channels":{"groups":[],"chat":"room","voice":"room","direct":true}""",
                """"audience":{"managed":false,"group":null,"scope":null,"roomChat":true,"groupChat":false,"direct":true""" +
                    ""","canChat":true,"voice":"room","canSpeak":true,"permissions":["kick"],"rulesOnly":false$audience}""",
                """"state":{"b":1.0,"a":[]},"version":7$fields""",
            )
        return parts.joinToString(",", "{", "}")
    }

    fun welcome(room: String = room()) = """{"type":"welcome","selfId":"$ME","room":$room}"""

    fun ticket(
        ticket: String = "t1",
        fields: String = "",
    ) = """{"roomId":"$ROOM","ticket":"$ticket","shard":"0001","recoveryMs":60000,"renewAfterMs":3000000$fields}"""
}

/** Virtual time with a fixed die. */
class TestTime(
    private val scope: TestScope,
) : PlayTime {
    var dice = 0.0

    override fun now(): Duration = 1_000_000.milliseconds + scope.currentTime.milliseconds

    override suspend fun sleep(duration: Duration) = delay(duration)

    override fun random(): Double = dice
}

/** Answers requests from a script, by the last part of their path. */
class ScriptedTransport(
    private val scope: TestScope,
) : PlayTransport {
    sealed interface Answer {
        class Status(
            val status: Int,
            val body: String,
        ) : Answer

        class Failure(
            val error: PlayError,
        ) : Answer

        /** Stays open until the request is cancelled. */
        data object Never : Answer

        /** Suspends until [deferred] resolves to another [Answer]. */
        class Wait(
            val deferred: CompletableDeferred<Answer>,
        ) : Answer
    }

    val requests = ArrayList<HTTPRequest>()
    private val moments = ArrayList<Pair<String, Long>>()
    private val answers = HashMap<String, List<Answer>>()

    /** The last answer of a path repeats. */
    fun on(
        path: String,
        vararg answers: Answer,
    ) {
        this.answers[path] = answers.asList()
    }

    private fun lastPart(url: String) = url.substringBefore('?').substringAfterLast('/')

    fun requests(path: String): List<HTTPRequest> = requests.filter { lastPart(it.url) == path }

    /** When the requests to this path came, in milliseconds since the test began. */
    fun moments(path: String): List<Long> = moments.filter { it.first == path }.map { it.second }

    override suspend fun send(request: HTTPRequest): HTTPResponse {
        val path = lastPart(request.url)
        requests += request
        moments += path to scope.currentTime
        val script = answers[path] ?: return HTTPResponse(404, refusal(404, "unscripted").body)
        if (script.size > 1) answers[path] = script.drop(1)
        return deliver(script.first())
    }

    private suspend fun deliver(answer: Answer): HTTPResponse = when (answer) {
        is Answer.Status -> HTTPResponse(answer.status, answer.body)
        is Answer.Failure -> throw answer.error
        Answer.Never -> awaitCancellation()
        is Answer.Wait -> deliver(answer.deferred.await())
    }

    companion object {
        fun data(json: String) = Answer.Status(200, "{\"data\":$json}")

        fun refusal(
            status: Int,
            code: String,
            details: String = "null",
        ) = Answer.Status(status, """{"error":{"code":"$code","message":"","details":$details}}""")
    }
}

/** The other end of a socket, in the hands of the test. */
class ScriptedSocket(
    val url: String,
    val subprotocol: String?,
) : PlaySocket {
    private val output = Channel<SocketEvent>(Channel.UNLIMITED)
    override val events: ReceiveChannel<SocketEvent> = output
    override var bufferedBytes = 0

    /** Text as it is, binary frames as hex. */
    val sent = ArrayList<String>()
    val pings = ArrayList<(Boolean) -> Unit>()
    var closed: Pair<Int, String>? = null
        private set

    /** Every text frame after the authentication. */
    val commands: List<JSONValue> get() =
        sent.filter { it.startsWith("{") }.map { JSONValue.parse(it) }.filter {
            it["type"]?.string !=
                "auth"
        }

    override fun send(text: String) {
        sent += text
    }

    @OptIn(ExperimentalStdlibApi::class)
    override fun send(bytes: ByteArray) {
        sent += bytes.toHexString()
    }

    override fun ping(answer: (Boolean) -> Unit) {
        pings += answer
    }

    override fun close(
        code: Int,
        reason: String,
    ) {
        closed = closed ?: (code to reason)
        output.cancel()
    }

    // The server's side

    fun open() {
        output.trySend(SocketEvent.Opened)
    }

    fun receive(text: String) {
        output.trySend(SocketEvent.Text(text))
    }

    fun receive(bytes: ByteArray) {
        output.trySend(SocketEvent.Binary(bytes))
    }

    fun drop(
        code: Int = 1006,
        reason: String = "",
    ) {
        output.trySend(SocketEvent.Closed(code, reason))
        output.close()
    }

    fun pong(isAlive: Boolean = true) = pings.forEach { it(isAlive) }

    fun acknowledge(
        command: JSONValue,
        error: String? = null,
    ) = receive(
        RawJSON.objectOf("type" to RawJSON.of("ack"), "id" to command["id"]?.raw, "error" to error?.let { RawJSON.of(it) }).text,
    )
}

class ScriptedDialer : PlaySocketDialer {
    val sockets = ArrayList<ScriptedSocket>()

    /** What the server does with new connections. The last one repeats. */
    private var behaviors: List<(ScriptedSocket) -> Unit> = listOf(welcome())

    fun on(vararg behaviors: (ScriptedSocket) -> Unit) {
        this.behaviors = behaviors.asList()
    }

    override fun dial(
        url: String,
        subprotocol: String?,
    ): PlaySocket {
        val socket = ScriptedSocket(url, subprotocol)
        sockets += socket
        val behavior = behaviors.first()
        if (behaviors.size > 1) behaviors = behaviors.drop(1)
        behavior(socket)
        return socket
    }

    companion object {
        /** Opens and welcomes at once. */
        fun welcome(room: String = Sample.room()): (ScriptedSocket) -> Unit = {
            it.open()
            it.receive(Sample.welcome(room))
        }

        val refuseUpgrade: (ScriptedSocket) -> Unit = { it.drop() }
    }
}

/** An entrance to the play service whose network, socket and clock belong to the test. */
class Harness(
    val scope: TestScope,
) {
    val transport = ScriptedTransport(scope)
    val dialer = ScriptedDialer()
    val time = TestTime(scope)
    val progress = ArrayList<RoomWait>()
    private val environment = PlayEnvironment(transport, dialer, time, StandardTestDispatcher(scope.testScheduler))
    private val api = PlayAPI(PlayEndpoint("https://test.invalid/v3", "test"), transport)

    init {
        transport.on("join", ScriptedTransport.data(Sample.ticket()))
        transport.on("rooms", ScriptedTransport.data(Sample.ticket()))
        transport.on("resume", ScriptedTransport.data(Sample.ticket("t2")))
    }

    internal suspend fun enter(
        door: RoomAdmission.Door,
        options: String = "{}",
    ): RoomConnection = RoomAdmission(api, "grant", environment, progress::add).enter(door, RawJSON.trusted(options))

    internal suspend fun join(options: String = "{}"): RoomConnection = enter(RoomAdmission.Door.Join(Sample.ROOM), options)
}

/** A room that is joined and in the hands of the test. */
internal class Seat private constructor(
    val play: Harness,
    val room: RoomConnection,
) {
    val log = ArrayList<RoomEvent>()
    var hasEnded = false
        private set
    val socket: ScriptedSocket get() = play.dialer.sockets.last()
    val snapshots get() = log.filterIsInstance<RoomEvent.Snapshot>().map { it.room }
    val statuses get() = snapshots.map { it.status }
    val resumes get() = play.transport.moments("resume")

    /** Runs a command and lets the room answer it. */
    suspend fun <T> answered(
        error: String? = null,
        operation: suspend (RoomConnection) -> T,
    ): Pair<JSONValue, T> {
        val before = socket.commands.size
        val result = CompletableDeferred<Result<T>>()
        play.scope.backgroundScope.launch { result.complete(runCatching { operation(room) }) }
        play.scope.runCurrent()
        val command = socket.commands[before]
        socket.acknowledge(command, error)
        return command to result.await().getOrThrow()
    }

    companion object {
        suspend fun take(
            scope: TestScope,
            ticket: String = Sample.ticket(),
            room: String = Sample.room(),
        ): Seat {
            val play = Harness(scope)
            play.transport.on("join", ScriptedTransport.data(ticket))
            play.dialer.on(ScriptedDialer.welcome(room))
            val seat = Seat(play, play.join())
            scope.backgroundScope.launch {
                seat.room.events.collect { seat.log += it }
                seat.hasEnded = true
            }
            scope.runCurrent()
            return seat
        }
    }
}

suspend fun assertRefused(
    code: String,
    message: String? = null,
    operation: suspend () -> Any?,
) {
    val outcome =
        try {
            "a result: ${operation()}"
        } catch (error: PlayError) {
            error.code
        }
    assertEquals(code, outcome, message)
}

internal val connected = RoomSnapshot.Status.Connected
internal val reconnecting = RoomSnapshot.Status.Reconnecting
internal val closed = RoomSnapshot.Status.Closed
