package me.onvo.feature.rooms.entrance

import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.result.AppResult
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.RoomsRepository

/**
 * The way into a room from outside the player: the sheet stays in front while the game loads and
 * the room decides, and the player comes up once there is a seat.
 *
 * [PlayCenter] owns the attempt itself, so closing the sheet does not lose it. This follows it and
 * tells whoever is there how it went. Call everything on the main thread.
 *
 * @param scope lives as long as the app and runs on the main thread.
 * @param remember keeps a room this device opened. The service has no list of them.
 */
class RoomEntrance(
    private val play: PlayCenter,
    private val scope: CoroutineScope,
    private val remember: (OpenedRoom) -> Unit,
    private val clock: Clock = Clock.System,
) {
    /** Where somebody wants to go. */
    data class Goal(
        val game: String,
        /** Null for a new room. */
        val room: String?,
    )

    data class State(
        /** Null when nobody is on the way. */
        val goal: Goal? = null,
        val status: RoomEntryStatus = RoomEntryStatus.Idle,
        /** The last try for a goal that a sheet is still about. */
        val outcome: Outcome? = null,
    ) {
        fun statusFor(goal: Goal?): RoomEntryStatus? = status.takeIf { goal != null && goal == this.goal }

        fun outcomeFor(goal: Goal?): Outcome? = outcome?.takeIf { it.goal == goal }
    }

    sealed interface Outcome {
        val goal: Goal

        data class Arrived(
            override val goal: Goal,
            val room: String,
        ) : Outcome

        data class Refused(
            override val goal: Goal,
            /** The word of the service. Null when the game itself did not start. */
            val code: String?,
            val textKey: String,
        ) : Outcome
    }

    /** How it went when no sheet was there to say it. */
    sealed interface News {
        data class Arrived(
            val room: String,
            val isNew: Boolean,
        ) : News

        data class Refused(
            val textKey: String,
        ) : News
    }

    /** One open sheet. Two of them can be about the same goal while one replaces the other. */
    class Watcher

    private val current = MutableStateFlow(State())
    val state: StateFlow<State> = current.asStateFlow()

    private val pending = Channel<News>(Channel.BUFFERED)
    val news: Flow<News> = pending.receiveAsFlow()

    private val watchers = mutableMapOf<Watcher, Goal?>()
    private var following: Job? = null

    /** A game that was only started to get into a room. */
    private var unused: String? = null

    /** Call it when a sheet opens and when its goal changes. */
    fun watch(
        watcher: Watcher,
        goal: Goal?,
    ) {
        watchers[watcher] = goal
    }

    /** The sheet closed. A request goes on; a game that was started for nothing ends. */
    fun unwatch(watcher: Watcher) {
        watchers.remove(watcher)
        current.update { state -> if (state.outcome?.goal?.let(::isWatched) == false) state.copy(outcome = null) else state }
        if (current.value.goal == null) endUnused()
    }

    /** Somebody has to agree first: entering would end the room this device sits in. */
    fun leavesAnotherRoom(goal: Goal): Boolean {
        val room = play.nowPlaying.value?.roomId ?: return false
        return room != goal.room
    }

    fun join(
        entry: PlayEntry.Join,
        game: String,
    ) = enter(entry, Goal(game, entry.roomId), null)

    fun create(
        options: RoomOptions,
        game: String,
    ) = enter(PlayEntry.Create(options), Goal(game, null), options.name)

    private fun enter(
        entry: PlayEntry,
        goal: Goal,
        name: String?,
    ) {
        val before = play.nowPlaying.value
        val hadGame = play.stage.value != PlayStage.None && before?.gameId == goal.game
        if (play.roomEntry.value.isBusy) play.cancelRoomEntry()
        play.open(PlayRequest(goal.game, entry))
        if (play.pendingSwitch.value != null) play.confirmSwitch()
        // The sheet stays in front. The player comes up once there is a seat.
        play.minimize()
        if (!hadGame) unused = goal.game
        val status = play.roomEntry.value
        current.value = State(goal, if (status.isBusy) status else RoomEntryStatus.Entering(creating = goal.room == null))
        following?.cancel()
        following = scope.launch { follow(goal, before?.roomId, name) }
    }

    fun cancel() {
        following?.cancel()
        if (current.value.goal != null) play.cancelRoomEntry()
        finish(null)
        endUnused()
    }

    /** The sheet has reacted to it. */
    fun consume(outcome: Outcome) = current.update { if (it.outcome == outcome) it.copy(outcome = null) else it }

    private sealed interface Step {
        data class Seated(
            val playing: NowPlaying,
            val room: String,
        ) : Step

        data class Refused(
            val code: String?,
            val textKey: String,
        ) : Step

        /** Somebody closed the game, opened another one or took the request back in the player. */
        data object Over : Step
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(
        goal: Goal,
        oldRoom: String?,
        name: String?,
    ) {
        var hasStarted = false
        // The player can still name the last game right after it was asked for this one.
        var isThisGame = false
        val step =
            combine(play.stage, play.nowPlaying, play.roomEntry, ::Triple)
                .mapLatest { (stage, playing, status) ->
                    val wasThisGame = isThisGame
                    isThisGame = isThisGame || playing?.gameId == goal.game
                    val room = playing?.takeIf { it.gameId == goal.game }?.roomId
                    when {
                        stage == PlayStage.None -> Step.Over
                        wasThisGame && playing?.gameId != goal.game -> Step.Over
                        room != null && (if (goal.room == null) room != oldRoom else room == goal.room) -> Step.Seated(playing, room)
                        status is RoomEntryStatus.Failed -> Step.Refused(status.code, status.textKey)
                        status.isBusy -> {
                            hasStarted = true
                            current.update { it.copy(status = status) }
                            null
                        }
                        // The player is quiet for a moment while it leaves the last room, and between
                        // the seat and its room. Only a long silence means something.
                        hasStarted -> {
                            delay(QUIET)
                            Step.Over
                        }
                        else -> {
                            delay(LONGEST_START)
                            Step.Refused("timeout", "player.error.timeout")
                        }
                    }
                }.first { it != null }
        when (step) {
            is Step.Seated -> arrived(goal, step, name)
            is Step.Refused -> refused(Outcome.Refused(goal, step.code, step.textKey))
            Step.Over, null -> giveUp()
        }
    }

    private fun arrived(
        goal: Goal,
        seat: Step.Seated,
        name: String?,
    ) {
        unused = null
        val title = seat.playing.roomName ?: name ?: seat.playing.title
        if (goal.room == null) remember(OpenedRoom(seat.room, goal.game, title, clock.now()))
        if (isWatched(goal)) return finish(Outcome.Arrived(goal, seat.room))
        finish(null)
        // In front, the player shows the room itself.
        if (play.stage.value != PlayStage.FullScreen) pending.trySend(News.Arrived(title, isNew = goal.room == null))
    }

    private fun refused(refusal: Outcome.Refused) {
        // The game runs an old release. The next try starts with the live one.
        if (refusal.code == "conflict") {
            unused = null
            play.close()
        }
        if (isWatched(refusal.goal)) return finish(refusal)
        finish(null)
        if (play.stage.value != PlayStage.FullScreen) pending.trySend(News.Refused(refusal.textKey))
        endUnused()
    }

    private fun giveUp() {
        finish(null)
        endUnused()
    }

    private fun finish(outcome: Outcome?) {
        current.value = State(outcome = outcome)
    }

    private fun isWatched(goal: Goal) = watchers.values.any { it == goal }

    /**
     * Nobody asked for a game that plays alone in the background. An open sheet keeps it for the
     * next try, and somebody who brought it to the front wants to play it.
     */
    private fun endUnused() {
        val game = unused ?: return
        if (watchers.isNotEmpty()) return
        unused = null
        val playing = play.nowPlaying.value
        val isIdle = play.stage.value == PlayStage.Minimized && playing?.roomId == null && !play.roomEntry.value.isBusy
        if (isIdle && (playing == null || playing.gameId == game)) play.close()
    }

    // Ending a room that was opened here

    /**
     * Ends a room for everybody. The service listens only to the seat of the host, so without one
     * this device takes the seat for a moment.
     *
     * @return false when the room is still open.
     */
    suspend fun end(
        room: OpenedRoom,
        rooms: RoomsRepository,
    ): Boolean {
        val isOver =
            when {
                play.nowPlaying.value?.roomId == room.id -> play.endRoom()
                rooms.end(room.game, room.id) is AppResult.Success -> true
                else -> endFromSeat(room)
            }
        if (isOver) rooms.forget(room.id)
        return isOver
    }

    private suspend fun endFromSeat(room: OpenedRoom): Boolean {
        // Never at the cost of a room somebody plays in.
        if (current.value.goal != null || play.nowPlaying.value?.roomId != null) return false
        val hadGame = play.stage.value != PlayStage.None && play.nowPlaying.value?.gameId == room.game
        play.open(PlayRequest(room.game, PlayEntry.Join(room.id)))
        if (play.pendingSwitch.value != null) play.confirmSwitch()
        play.minimize()
        if (!hadGame) unused = room.game
        try {
            val seat =
                withTimeoutOrNull(LONGEST_START) {
                    combine(play.nowPlaying, play.roomEntry, ::Pair)
                        .first { (playing, status) -> playing?.roomId == room.id || status is RoomEntryStatus.Failed }
                        .first
                        ?.takeIf { it.roomId == room.id }
                }
            if (seat == null) {
                play.cancelRoomEntry()
                return false
            }
            if (seat.isHost) return play.endRoom()
            play.leaveRoom()
            return false
        } finally {
            endUnused()
        }
    }

    private companion object {
        val QUIET = 700.milliseconds

        /** Leaving the last room can take five seconds, and asking whether it waits for its host more. */
        val LONGEST_START = 15.seconds
    }
}
