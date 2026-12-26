package me.onvo.shared.cards.invite

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.SharePlan
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.InvitesRepository
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.shared.cards.cardServices

/** A room that is opened in order to give it to somebody. */
data class RoomErrand(
    val purpose: Purpose,
    val game: String,
) {
    sealed interface Purpose {
        /** The room goes onto an invitation, so it has to be public. */
        data class Invite(
            val source: InviteSource,
        ) : Purpose

        data class Chat(
            val chat: ChatID,
            val name: String,
        ) : Purpose
    }

    val needsPublicRoom: Boolean get() = purpose is Purpose.Invite

    sealed interface Result {
        val errand: RoomErrand

        data class Done(
            override val errand: RoomErrand,
        ) : Result

        data class Failed(
            override val errand: RoomErrand,
            val room: String,
            val problem: AttachResult,
        ) : Result
    }
}

/**
 * Remembers whom the next room is for. The sheet that asked for the room is long gone when this
 * device sits in it, so the errand belongs to the login and not to a screen.
 *
 *     errands.begin(RoomErrand(Purpose.Invite(source), game))
 *     navigator.present(Sheet.CreateRoom(game))
 *
 * The sheet that opens rooms holds [RoomErrandEffect], so that a change of mind ends the errand.
 */
class RoomErrands(
    private val scope: CoroutineScope,
    private val play: PlayCenter,
    private val games: GamesRepository,
    private val rooms: RoomsRepository,
    private val invites: InvitesRepository,
    private val outbox: () -> ChatOutbox,
    session: SessionStore,
) {
    private val waiting = MutableStateFlow<RoomErrand?>(null)
    private val finished = MutableStateFlow<RoomErrand.Result?>(null)

    /** Whom the next room is for. The form for a new room reads it: an invitation needs a public one. */
    val current: StateFlow<RoomErrand?> = waiting.asStateFlow()

    /** What became of the last errand. Whoever tells the person takes it with [told]. */
    val result: StateFlow<RoomErrand.Result?> = finished.asStateFlow()

    private var watch: Job? = null
    private var delivery: Job? = null
    private var closing: Job? = null

    init {
        // Nothing of one account goes out from the next one.
        scope.launch {
            session.state.map { it.member?.id }.distinctUntilChanged().drop(1).collect {
                drop()
                finished.value = null
            }
        }
    }

    /** Call it right before the sheet that opens the room. */
    fun begin(errand: RoomErrand) {
        drop()
        finished.value = null
        waiting.value = errand
        val before = play.nowPlaying.value?.roomId
        watch =
            scope.launch {
                var arrived: String? = null
                play.nowPlaying.collect { now ->
                    val room = now?.hostedRoom(errand.game)?.takeIf { it != before }
                    if (room != null && arrived == null) {
                        arrived = room
                        deliver(errand, room)
                    } else if (arrived != null && now?.roomId == null) {
                        // The host left before the room was given away.
                        drop()
                    }
                }
            }
    }

    /** Nobody opened a room, or its host left before it was ready. Nothing is given away. */
    fun drop() {
        listOf(watch, delivery, closing).forEach { it?.cancel() }
        waiting.value = null
    }

    /** Tries the same room again. */
    fun retry(failed: RoomErrand.Result.Failed) {
        drop()
        finished.value = null
        waiting.value = failed.errand
        deliver(failed.errand, failed.room)
    }

    fun told(result: RoomErrand.Result) {
        finished.compareAndSet(result, null)
    }

    internal fun formOpened() {
        closing?.cancel()
    }

    /** The form closes when the room is on its way, and also when somebody changed their mind. */
    internal fun formClosed() {
        val errand = waiting.value ?: return
        if (delivery?.isActive == true) return
        closing?.cancel()
        closing =
            scope.launch {
                delay(1.seconds)
                combine(play.roomEntry, play.pendingSwitch, play.nowPlaying) { entry, pending, now ->
                    entry.isUnderway || pending?.gameId == errand.game || now?.hostedRoom(errand.game) != null
                }.collect { isUnderway ->
                    if (!isUnderway && delivery?.isActive != true) drop()
                }
            }
    }

    private fun deliver(
        errand: RoomErrand,
        room: String,
    ) {
        if (delivery?.isActive == true) return
        delivery =
            scope.launch {
                val problem =
                    when (val purpose = errand.purpose) {
                        is RoomErrand.Purpose.Invite ->
                            invites
                                .attach(
                                    purpose.source,
                                    room,
                                    isNew = true,
                                ).takeIf { it != AttachResult.Done }
                        is RoomErrand.Purpose.Chat -> send(purpose.chat, errand.game, room)
                    }
                finished.value = if (problem == null) RoomErrand.Result.Done(errand) else RoomErrand.Result.Failed(errand, room, problem)
                waiting.value = null
                closing?.cancel()
                watch?.cancel()
            }
    }

    private suspend fun send(
        chat: ChatID,
        game: String,
        room: String,
    ): AttachResult? {
        val live = games.peek(game) ?: games.load(game).getOrNull()
        val details = live?.let { rooms.check(it, room) as? RoomCheck.Found }?.details?.room
        val facts = SharePlan.RoomFacts(id = room, isListed = details?.listed ?: false, isLocked = details?.locked == true)
        val plan = SharePlan(game, isMultiplayer = true, room = facts)
        val card = if (plan.takesCard) GameRef(id = game, kind = GameShareKind.Room, room = room) else null
        // One message for all attempts, so that it can arrive only once.
        val message = OutboxMessage.to(chat, plan.text("", GameLimits.comment), card)
        for (pause in pauses) {
            val failure = (outbox().deliver(message) as? AppResult.Failure)?.error ?: return null
            val isClosed = (message.next(failure) as? OutboxMessage.Next.Fail)?.why == OutboxMessage.Failure.RoomClosed
            if (!isClosed) return AttachResult.Failed
            delay(pause)
        }
        return if (outbox().deliver(message) is AppResult.Failure) AttachResult.RoomClosed else null
    }

    private fun NowPlaying.hostedRoom(game: String): String? = roomId?.takeIf { isHost && gameId == game }

    private val RoomEntryStatus.isUnderway: Boolean get() = this != RoomEntryStatus.Idle && this !is RoomEntryStatus.Failed

    private companion object {
        /** A new room needs a moment until the directory knows it. */
        val pauses = listOf(300.milliseconds, 600.milliseconds, 1.seconds, 2.seconds, 2.seconds)
    }
}

/** Put it into the sheet that opens rooms, so that an errand ends when the sheet closes without a room. */
@Composable
fun RoomErrandEffect() {
    val errands = cardServices()?.errands ?: return
    DisposableEffect(errands) {
        errands.formOpened()
        onDispose { errands.formClosed() }
    }
}
