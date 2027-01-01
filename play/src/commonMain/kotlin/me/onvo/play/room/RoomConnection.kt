package me.onvo.play.room

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCollection
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomMove
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.motion.MotionError
import me.onvo.play.motion.MotionReader
import me.onvo.play.motion.MotionWriter
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlaySocket
import me.onvo.play.network.SocketEvent
import me.onvo.play.network.decoded
import me.onvo.play.network.durationOfMilliseconds

/**
 * One seat in a room over one socket at a time. The same as `openRoom` in
 * packages/onvo/src/index.ts.
 *
 * Commands wait for the answer of the room. Signals do not and may be lost. When the connection
 * is lost the seat is resumed; only a refusal by the service ends it.
 *
 * Everything that changes here runs on [context], one step at a time. The public functions switch
 * to it by themselves. Nothing of the connection survives [finish].
 */
internal class RoomConnection private constructor(
    ticket: SeatTicket,
    seat: SeatHandshake.Seat,
    url: String,
    private val service: SeatService,
    private val environment: PlayEnvironment,
) : RoomLink {
    override val id: String = ticket.roomId
    private val feed = RoomFeed()
    override val events: Flow<RoomEvent> = feed.events

    private val context = environment.dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + context)

    var room: RoomSnapshot = seat.snapshot
        private set
    var isStopped = false
        private set

    /** The live socket. Null while the seat is being resumed and after the end. */
    var socket: PlaySocket? = null
        private set

    private val recovery =
        RoomRecovery(
            connection = this,
            scope = scope,
            service = service,
            handshake = SeatHandshake(ticket.roomId, ticket.shard, environment),
            time = environment.time,
            window = (durationOfMilliseconds(ticket.recoveryMs) ?: Duration.ZERO).coerceIn(Duration.ZERO, 90.seconds),
            url = url,
        )

    private class PendingCommand(
        val type: String,
        val answer: CompletableDeferred<RawJSON?>,
        val deadline: Job,
    )

    private var sequence = 0
    private val pending = LinkedHashMap<String, PendingCommand>()

    private var reader: MotionReader? = null
    private var writer: MotionWriter? = null
    private var pacer = SignalPacer()
    private var pacing: Job? = null

    // Connection

    /** Starts using a socket whose handshake is done. */
    fun adopt(
        seat: SeatHandshake.Seat,
        renewAfter: Double?,
    ) {
        val current = seat.socket
        socket = current
        reader = if (seat.usesMotion) MotionReader() else null
        writer = if (seat.usesMotion) MotionWriter() else null
        room = seat.snapshot
        recovery.scheduleRenewal(renewAfter)
        // Last, because from here on the other thread goes on.
        scope.launch {
            // The channel keeps everything that arrived since the welcome.
            while (socket === current) receive(current.events.receiveCatching().getOrNull() ?: SocketEvent.Closed(1006, ""), current)
        }
    }

    private fun receive(
        event: SocketEvent,
        source: PlaySocket,
    ) {
        if (source !== socket || isStopped) return
        when (event) {
            SocketEvent.Opened -> Unit
            is SocketEvent.Text -> receive(event.text)
            is SocketEvent.Binary -> receive(event.bytes)
            is SocketEvent.Closed -> {
                val isFinal = event.code >= 4000 || event.code == 1000
                if (isFinal) finish(SeatHandshake.closeReason(event)) else connectionLost()
            }
        }
    }

    private fun receive(text: String) {
        when (val frame = RoomFrame.parse(text)) {
            null -> refuse("bad_frame")
            is RoomFrame.Room -> {
                val next = roomSnapshot(frame.room, room.selfID) ?: return refuse("bad_frame")
                change { next }
            }
            is RoomFrame.Requests -> change { it.copy(requests = frame.requests) }
            is RoomFrame.Ack ->
                if (frame.error != null) settle(frame.id, PlayError(frame.error)) else settle(frame.id, frame.access)
            is RoomFrame.Events -> frame.events.forEach(feed::send)
            is RoomFrame.GameChanged ->
                finish(PlayError.gameChanged.code, keepsVoice = frame.keepsVoice && frame.generation == room.generation + 1)
            is RoomFrame.Waiting, is RoomFrame.Welcome, RoomFrame.Unknown -> Unit
        }
    }

    private fun receive(bytes: ByteArray) {
        val reader = reader ?: return refuse("bad_frame")
        try {
            reader.read(bytes) { feed.send(RoomEvent.Signal(it.from, it.name, it.data)) }
        } catch (_: MotionError) {
            refuse("bad_motion")
        }
    }

    /** Both sides no longer agree on the protocol. Resuming would run into the same thing again. */
    private fun refuse(reason: String) {
        socket?.close(4000, reason)
        finish(reason)
    }

    fun connectionLost(resumeNow: Boolean = false) {
        if (isStopped) return
        val wasReconnecting = socket == null && room.status == RoomSnapshot.Status.Reconnecting
        detach("connection_lost")
        if (!wasReconnecting) change { it.copy(status = RoomSnapshot.Status.Reconnecting) }
        recovery.start(isUrgent = resumeNow)
    }

    /** Ends the seat for good. The closed snapshot is the last event. */
    fun finish(
        reason: String,
        keepsVoice: Boolean = false,
    ) {
        if (isStopped) return
        isStopped = true
        detach(reason)
        change { it.copy(status = RoomSnapshot.Status.Closed, reason = reason, keepsVoice = keepsVoice) }
        feed.finish()
        // Every timer, the resuming and the renewal live in there.
        scope.cancel()
    }

    private fun detach(reason: String) {
        socket?.close()
        socket = null
        recovery.cancelRenewal()
        pacing?.cancel()
        pacing = null
        pacer = SignalPacer()
        writer = null
        reader = null
        for ((id, command) in pending.toList()) {
            // The room that closes as it was asked to has answered, with or without the acknowledgement.
            val isDone = (command.type == "end" && reason == "ended") || (command.type == "leave" && reason == "left")
            if (isDone) settle(id, null) else settle(id, PlayError(reason))
        }
    }

    fun change(update: (RoomSnapshot) -> RoomSnapshot) {
        room = update(room)
        feed.send(RoomEvent.Snapshot(room))
    }

    /** A timer. A cancelled one never runs, even when its time was already up. */
    private fun after(
        delay: Duration,
        action: suspend () -> Unit,
    ): Job = scope.launch {
        environment.time.sleep(delay)
        action()
    }

    // Commands

    override suspend fun snapshot(): RoomSnapshot = withContext(context) { room }

    /** Sends a command and waits for its acknowledgement. */
    private suspend fun command(message: RoomMessage): RawJSON? = withContext(context) { submit(message).await() }

    private fun submit(message: RoomMessage): CompletableDeferred<RawJSON?> {
        val socket = socket
        if (socket == null || room.status != RoomSnapshot.Status.Connected) throw PlayError.offline
        if (pending.size >= MAX_PENDING || socket.bufferedBytes > MAX_COMMAND_BACKLOG) throw PlayError("backpressure")
        sequence += 1
        val id = sequence.toString()
        val text = message.text(id)
        if (text.byteCount > RoomRules.maxCommandBytes) throw PlayError("too_large")
        val deadline =
            after(5.seconds) {
                settle(id, PlayError("ack_timeout"))
                // A path can die without a notice, and then the system takes minutes to report it.
                // Not in here, because settling ended this timer.
                scope.launch { recovery.wakeUp() }
            }
        val answer = CompletableDeferred<RawJSON?>()
        pending[id] = PendingCommand(message.type, answer, deadline)
        socket.send(text.text)
        return answer
    }

    private fun settle(
        id: String,
        access: RawJSON?,
    ) {
        pending.remove(id)?.let {
            it.deadline.cancel()
            it.answer.complete(access)
        }
    }

    private fun settle(
        id: String,
        error: PlayError,
    ) {
        pending.remove(id)?.let {
            it.answer.completeExceptionally(error)
            it.deadline.cancel()
        }
    }

    override suspend fun perform(command: RoomCommand) {
        command(command.message())
    }

    override suspend fun chat(
        text: String,
        to: RoomChatTarget,
    ) = chat(text, to, reply = null)

    override suspend fun chat(
        text: String,
        to: RoomChatTarget,
        reply: String?,
    ) {
        if (text.length > MAX_CHAT_LENGTH || text.all { it.isWhitespace() || it == '\uFEFF' }) throw PlayError("invalid_chat")
        withContext(context) {
            val fields =
                buildList {
                    add("text" to RawJSON.of(text))
                    addAll(address(to))
                    if (reply != null) add("reply" to RawJSON.of(reply))
                }
            submit(RoomMessage("chat", *fields.toTypedArray())).await()
        }
    }

    override suspend fun react(
        emoji: String?,
        message: String,
        target: RoomChatTarget,
    ) {
        withContext(context) {
            val fields =
                buildList {
                    add("message" to RawJSON.of(message))
                    add("emoji" to (emoji?.let { RawJSON.of(it) } ?: RawJSON.Null))
                    addAll(address(target))
                }
            submit(RoomMessage("react", *fields.toTypedArray())).await()
        }
    }

    private fun address(target: RoomChatTarget): List<Pair<String, RawJSON?>> = when (target) {
        RoomChatTarget.Room -> listOf("channel" to RawJSON.of("room"))
        RoomChatTarget.Group -> listOf("channel" to RawJSON.of("group"), "scope" to room.audience.scope?.let { RawJSON.of(it) })
        is RoomChatTarget.Direct -> listOf("channel" to RawJSON.of("direct"), "to" to RawJSON.of(target.seat))
    }

    override suspend fun send(
        name: String,
        data: RawJSON,
        to: String?,
    ) {
        if (!RoomRules.isEventName(name) || (to != null && to.length !in 1..64)) throw PlayError("invalid_event")
        withContext(context) {
            val receiver = if (to == "@group") "@group:" + (room.audience.scope ?: throw PlayError("group_changed")) else to
            submit(RoomMessage("event", "name" to RawJSON.of(name), "data" to data, "to" to receiver?.let { RawJSON.of(it) })).await()
        }
    }

    override suspend fun setState(
        state: RawJSON,
        expecting: Int?,
    ) {
        withContext(context) {
            submit(RoomMessage("state", "state" to state, "expectedVersion" to RawJSON.of(expecting ?: room.version))).await()
        }
    }

    override suspend fun voiceAccess(): RoomVoiceAccess = (command(RoomMessage("voice")) ?: throw PlayError("voice_unavailable")).decoded()

    override suspend fun people(): List<RoomSeatProfile> = service.people()

    override suspend fun switchGame(game: String) {
        if (game.length !in 1..64 || game.startsWith("link_") || !game.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }) {
            throw PlayError("invalid_game")
        }
        val generation =
            withContext(context) {
                if (!room.isHost) throw PlayError("host_only")
                if (isStopped || room.status != RoomSnapshot.Status.Connected) throw PlayError.offline
                room.generation
            }
        service.switchGame(game, generation)
    }

    override suspend fun follow(): RoomMove {
        val canFollow = withContext(context) { isStopped && room.reason == PlayError.gameChanged.code }
        if (!canFollow) throw PlayError.offline
        return SeatMover(service, environment).move()
    }

    override suspend fun reconnectNow() {
        scope.launch { recovery.wakeUp() }.join()
    }

    override suspend fun leave() {
        // Not in the coroutine of the caller, who may be cancelled while the room answers.
        scope
            .launch {
                try {
                    submit(RoomMessage("leave")).await()
                } catch (_: PlayError) {
                    // Without an answer the seat stays reserved for a while, but this player is gone.
                }
                finish("left")
            }.join()
    }

    // Documents

    override suspend fun documents(collection: String): DocumentStore {
        if (!RoomRules.isCollection(collection)) throw PlayError.validationFailed
        return withContext(context) {
            val belongsToGroup = room.collections.any { it.name == collection && it.write == RoomCollection.Writers.Group }
            if (!belongsToGroup) return@withContext service.documents(collection)
            // A store that is still in use after a group change must not reach the new group.
            val scope = room.audience.scope
            service.documents(collection, scope) { isCurrentGroup(scope) }
        }
    }

    private suspend fun isCurrentGroup(scope: String?): Boolean = withContext(context) {
        scope != null && room.status == RoomSnapshot.Status.Connected && room.audience.scope == scope
    }

    // Signals

    override suspend fun signal(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ): Boolean = move(name, data, toGroup, isCompact = false)

    override suspend fun sync(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
    ): Boolean = move(name, data, toGroup, isCompact = true)

    private suspend fun move(
        name: String,
        data: RawJSON,
        toGroup: Boolean,
        isCompact: Boolean,
    ): Boolean {
        if (!RoomRules.isEventName(name)) throw PlayError("invalid_event")
        return withContext(context) {
            val scope = if (toGroup) room.audience.scope ?: return@withContext false else null
            if (!canSignal(scope)) return@withContext false
            val item = SignalPacer.Item(name, data, scope, isCompact)
            when (pacer.offer(item, environment.time.now(), room.signalRate)) {
                SignalPacer.Decision.Send -> transmit(item)
                SignalPacer.Decision.Queued -> schedulePacing()
                SignalPacer.Decision.Dropped -> return@withContext false
            }
            true
        }
    }

    private fun canSignal(scope: String?): Boolean {
        val socket = socket ?: return false
        return room.status == RoomSnapshot.Status.Connected &&
            socket.bufferedBytes <= MAX_SIGNAL_BACKLOG &&
            !room.audience.rulesOnly &&
            (scope == null || scope == room.audience.scope) &&
            room.me?.spectator != true
    }

    private fun schedulePacing() {
        if (pacing != null) return
        pacing =
            after(pacer.wait ?: return) {
                pacing = null
                val item = pacer.next(environment.time.now(), room.signalRate)
                // Nobody waits for the result, and the player may have changed groups meanwhile.
                if (item != null && canSignal(item.scope)) {
                    try {
                        transmit(item)
                    } catch (_: PlayError) {
                        // Too large. The next value of this stream may fit again.
                    }
                }
                schedulePacing()
            }
    }

    private fun transmit(item: SignalPacer.Item) {
        val packet =
            writer?.let { writer ->
                JSONValue.parseOrNull(item.data)?.let { writer.encode(item.name, it, item.scope, item.isCompact) }
            }
        if (packet != null) {
            socket?.send(packet)
            return
        }
        val frame =
            RawJSON.objectOf(
                "v" to RawJSON.of(1),
                "type" to RawJSON.of("signal"),
                "name" to RawJSON.of(item.name),
                "data" to item.data,
                "scope" to item.scope?.let { RawJSON.of(it) },
            )
        if (frame.byteCount > RoomRules.maxSignalBytes) throw PlayError("too_large")
        socket?.send(frame.text)
    }

    companion object {
        private const val MAX_PENDING = 64
        private const val MAX_COMMAND_BACKLOG = 128 * 1024
        private const val MAX_SIGNAL_BACKLOG = 32 * 1024
        private const val MAX_CHAT_LENGTH = 500

        fun open(
            seat: SeatHandshake.Seat,
            ticket: SeatTicket,
            url: String,
            service: SeatService,
            environment: PlayEnvironment,
        ): RoomConnection = RoomConnection(ticket, seat, url, service, environment).also { it.adopt(seat, ticket.renewAfterMs) }
    }
}
