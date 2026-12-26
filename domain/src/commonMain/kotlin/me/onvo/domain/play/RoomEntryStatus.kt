package me.onvo.domain.play

import kotlin.time.Instant

/** The way into a room, from the tap to the seat. A new room takes the same way. */
sealed interface RoomEntryStatus {
    data object Idle : RoomEntryStatus

    data class Entering(
        val creating: Boolean,
    ) : RoomEntryStatus

    /** All room servers are busy. The place in line is saved. */
    data class Queued(
        val position: Int,
    ) : RoomEntryStatus

    /** The host or a moderator has to let this person in. */
    data class AwaitingApproval(
        val until: Instant,
    ) : RoomEntryStatus

    /** The room is there but takes no more connections right now. */
    data object AwaitingCapacity : RoomEntryStatus

    /**
     * The last try is over without a seat. It stays until the next [PlayCenter.open] or
     * [PlayCenter.cancelRoomEntry].
     */
    data class Failed(
        /** The word of the room service, such as `bad_code`. Null when the game itself did not start. */
        val code: String?,
        /** Key of the sentence for people. */
        val textKey: String,
    ) : RoomEntryStatus

    val isBusy: Boolean get() = this != Idle && this !is Failed
}
