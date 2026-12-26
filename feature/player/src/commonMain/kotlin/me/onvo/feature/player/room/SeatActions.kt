package me.onvo.feature.player.room

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomSnapshot

/** What this player may do about one seat. The room checks again; this only decides what is offered. */
data class SeatActions(
    val profile: Boolean = false,
    val message: Boolean = false,
    val silence: Boolean = false,
    val hideMessages: Boolean = false,
    /** Groups the seat can be moved to. Empty when that is not up to this player. */
    val groups: ImmutableList<RoomGroup> = persistentListOf(),
    val mute: Boolean = false,
    val muteText: Boolean = false,
    val muteVoice: Boolean = false,
    val moderator: Boolean = false,
    val permissions: Boolean = false,
    val kick: Boolean = false,
    val ban: Boolean = false,
    val makeHost: Boolean = false,
) {
    /** Whether a menu has nothing to show. */
    val isEmpty: Boolean get() = this == SeatActions()

    companion object {
        fun of(
            seat: RoomMember,
            room: RoomSnapshot,
            hasProfile: Boolean,
            /** This player blocked the account. The room already hides its words and voice. */
            isBlocked: Boolean = false,
        ): SeatActions {
            val isMe = seat.id == room.selfID
            val isManager = room.isHost || room.me?.moderator == true
            // Moderators can not act on the host or on each other.
            val canAct = isManager && !isMe && seat.id != room.hostID && (room.isHost || !seat.moderator)
            val canAssign = room.can(RoomPermission.Assign) && !room.audience.managed && (canAct || (isMe && room.isHost))
            val canMute = canAct && room.can(RoomPermission.Mute)
            val isGuided = room.isHost && !isMe
            return SeatActions(
                profile = hasProfile,
                message = !isMe && !isBlocked && room.audience.direct && seat.connected && !seat.spectator,
                silence = !isMe && !isBlocked && room.isAudible,
                hideMessages = !isMe && !isBlocked && room.chat,
                groups = if (canAssign) room.channels.groups.toImmutableList() else persistentListOf(),
                mute = canMute,
                muteText = canMute,
                muteVoice = canMute && room.voiceAvailable,
                moderator = isGuided && seat.connected && !seat.spectator,
                permissions = isGuided && seat.moderator,
                kick = canAct && room.can(RoomPermission.Kick),
                ban = canAct && room.can(RoomPermission.Ban),
                makeHost = isGuided && seat.connected && !seat.guest && !seat.spectator,
            )
        }
    }
}

/** Something about a person that asks first. */
data class SeatConfirmation(
    val kind: Kind,
    val seat: String,
    val name: String,
) {
    /** [key] is the end of the text keys and the name of the command. */
    enum class Kind(
        val key: String,
    ) {
        MakeHost("makeHost"),
        Kick("kick"),
        Ban("ban"),
    }

    val command: RoomCommand
        get() =
            when (kind) {
                Kind.MakeHost -> RoomCommand.Transfer(seat)
                Kind.Kick -> RoomCommand.Kick(seat)
                Kind.Ban -> RoomCommand.Ban(seat)
            }

    /** The person can leave and the host can change while the question is on the screen. */
    fun isAllowed(room: RoomSnapshot?): Boolean {
        val member = room?.member(seat) ?: return false
        val actions = SeatActions.of(member, room, hasProfile = false)
        return when (kind) {
            Kind.MakeHost -> actions.makeHost
            Kind.Kick -> actions.kick
            Kind.Ban -> actions.ban
        }
    }
}

/** The one word that describes a seat, first match wins. */
enum class SeatStanding {
    Reconnecting,
    Host,
    Moderator,
    Spectator,
    Player,
    ;

    companion object {
        fun of(
            seat: RoomMember,
            hostId: String,
        ): SeatStanding = when {
            !seat.connected -> Reconnecting
            seat.id == hostId -> Host
            seat.moderator -> Moderator
            seat.spectator -> Spectator
            else -> Player
        }
    }
}

/** How the voice of a seat is doing right now, for the row of a person. */
enum class SeatVoice {
    Silenced,
    Speaking,
    MicOn,
    Listening,
    ;

    companion object {
        /** Null while there is no voice connection to tell anything about. */
        fun of(
            seat: String,
            isConnected: Boolean,
            silenced: Set<String>,
            speaking: Set<String>,
            openMics: Set<String>,
        ): SeatVoice? = when {
            !isConnected -> null
            seat in silenced -> Silenced
            seat in speaking -> Speaking
            seat in openMics -> MicOn
            else -> Listening
        }
    }
}
