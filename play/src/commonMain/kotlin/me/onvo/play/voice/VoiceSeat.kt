package me.onvo.play.voice

import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel

/** What voice needs to know about a seat. */
internal data class VoiceSeat(
    /** New in every room, so it also tells two rooms apart. */
    val id: String,
    val room: String,
    val revision: Int,
    val channel: Channel,
    /** The room socket is up. Voice needs it: only the room can take rights away in time. */
    val isConnected: Boolean,
    val maySpeak: Boolean,
) {
    sealed interface Channel {
        data object Room : Channel

        data class Group(
            val scope: String?,
        ) : Channel
    }

    fun isSame(other: VoiceSeat) = id == other.id && room == other.room

    companion object {
        /** Null when the room has no voice for this seat. */
        fun of(snapshot: RoomSnapshot?): VoiceSeat? {
            if (snapshot == null || !snapshot.isAudible || snapshot.status == RoomSnapshot.Status.Closed) return null
            val isConnected = snapshot.status == RoomSnapshot.Status.Connected
            val isGroup = snapshot.audience.voice == RoomVoiceChannel.Group
            return VoiceSeat(
                id = snapshot.selfID,
                room = snapshot.id,
                revision = snapshot.voiceRevision,
                channel = if (isGroup) Channel.Group(snapshot.audience.scope) else Channel.Room,
                isConnected = isConnected,
                maySpeak = isConnected && snapshot.me != null && snapshot.audience.canSpeak,
            )
        }
    }
}
