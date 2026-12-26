package me.onvo.play.contract

import kotlinx.coroutines.flow.Flow
import me.onvo.play.json.RawJSON

enum class RoomMedium(
    val wire: String,
) {
    Text("text"),
    Voice("voice"),
}

/** Everything a member, moderator or host can ask of a room, apart from chat and leaving. */
sealed interface RoomCommand {
    data class Ready(
        val isOn: Boolean,
    ) : RoomCommand

    data class Lock(
        val isOn: Boolean,
    ) : RoomCommand

    data class Listed(
        val isOn: Boolean,
    ) : RoomCommand

    data class Approval(
        val isOn: Boolean,
    ) : RoomCommand

    /** ISO alpha-2 codes for new players. Empty allows every country. */
    data class Countries(
        val codes: List<String>,
    ) : RoomCommand

    data class Decide(
        val request: String,
        val approve: Boolean,
    ) : RoomCommand

    data class Role(
        val member: String,
        val role: String?,
    ) : RoomCommand

    /** Without a medium both text and voice. */
    data class Mute(
        val member: String,
        val isOn: Boolean,
        val medium: RoomMedium? = null,
    ) : RoomCommand

    data class Moderator(
        val member: String,
        val isOn: Boolean,
        val permissions: List<RoomPermission>? = null,
    ) : RoomCommand

    data class Kick(
        val member: String,
    ) : RoomCommand

    data class Ban(
        val member: String,
    ) : RoomCommand

    data class Unban(
        val member: String,
    ) : RoomCommand

    data class Transfer(
        val member: String,
    ) : RoomCommand

    data class ChatEnabled(
        val isOn: Boolean,
    ) : RoomCommand

    data class VoiceEnabled(
        val isOn: Boolean,
    ) : RoomCommand

    data class Channels(
        val channels: RoomChannels,
    ) : RoomCommand

    data class Assign(
        val member: String,
        val group: String?,
    ) : RoomCommand

    data class SelectVoice(
        val channel: RoomVoiceChannel,
    ) : RoomCommand

    data object End : RoomCommand
}

sealed interface RoomEvent {
    /** Any change of the room, including its connection. `Closed` is always the last one. */
    data class Snapshot(
        val room: RoomSnapshot,
    ) : RoomEvent

    data class Event(
        val from: String,
        val name: String,
        val data: RawJSON,
        val isPrivate: Boolean,
    ) : RoomEvent

    data class Signal(
        val from: String,
        val name: String,
        val data: RawJSON,
    ) : RoomEvent

    data class Chat(
        val message: RoomChatMessage,
    ) : RoomEvent

    /** A document of a room collection changed. Read it again; the value is not sent. */
    data class Data(
        val change: RoomDataChange,
    ) : RoomEvent

    data class Release(
        val notice: ReleaseNotice,
    ) : RoomEvent
}

/**
 * One seat in a room. The connection resumes by itself; callers only see the status change.
 * Safe to use from any thread. Refusals are thrown as [PlayError].
 */
interface RoomLink {
    val id: String

    /**
     * In the order the room sent them. Made for one collector, once. Completes after `Closed`.
     * Has every change that [snapshot] shows. Only signals are dropped when nobody reads them.
     */
    val events: Flow<RoomEvent>

    suspend fun snapshot(): RoomSnapshot

    suspend fun perform(command: RoomCommand)

    suspend fun chat(
        text: String,
        to: RoomChatTarget,
    )

    /**
     * A reliable game event. [to] is a seat, `@group` for the current group, or null for everyone.
     * `@group:<scope>` is refused when the player is in another group by then.
     */
    suspend fun send(
        name: String,
        data: RawJSON,
        to: String? = null,
    )

    /** Only the host's writes are accepted. */
    suspend fun setState(
        state: RawJSON,
        expecting: Int? = null,
    )

    /** The latest value wins and may be lost. False when it was not sent. */
    suspend fun signal(
        name: String,
        data: RawJSON,
        toGroup: Boolean = false,
    ): Boolean

    /** Like [signal], but paces itself and rounds numbers to 32 bits. */
    suspend fun sync(
        name: String,
        data: RawJSON,
        toGroup: Boolean = false,
    ): Boolean

    suspend fun documents(collection: String): DocumentStore

    suspend fun voiceAccess(): RoomVoiceAccess

    /** Tells a waiting reconnect to try now: the network path changed or the app came back. */
    suspend fun reconnectNow()

    /** Gives the seat back and closes. Also finishes when the caller is cancelled meanwhile. */
    suspend fun leave()
}

/** Progress while entering a room. Cancelling the coroutine stops waiting and frees the place in line. */
sealed interface RoomWait {
    /** All room servers are busy. The position in line. */
    data class Queue(
        val position: Int,
    ) : RoomWait

    /** The host has to let this player in. [expiresAt] is UTC milliseconds. */
    data class Approval(
        val expiresAt: Long,
    ) : RoomWait

    /** The room is reachable but takes no more sockets right now. */
    data object Capacity : RoomWait
}

/**
 * The play service for one game and one identity. One grant is shared by every call.
 * Refusals are thrown as [PlayError].
 */
interface PlayService {
    /** False when the player has no account, so saves stay on the device. */
    val hasAccount: Boolean

    /** Saves that follow the account. Null without an account. */
    val accountDocuments: DocumentStore?

    /** Documents the creator shares with every player. Read only. Null in a preview. */
    val sharedDocuments: DocumentStore?

    suspend fun me(): RoomPerson

    suspend fun people(room: String): List<RoomSeatProfile>

    suspend fun rooms(): List<RoomListing>

    suspend fun benefits(): RoomBenefits

    suspend fun info(room: String): RoomListing

    /** [progress] may be called from any thread. */
    suspend fun create(
        options: RoomOptions,
        progress: (RoomWait) -> Unit = {},
    ): RoomLink

    /** [progress] may be called from any thread. */
    suspend fun join(
        room: String,
        options: RoomJoinOptions = RoomJoinOptions(),
        progress: (RoomWait) -> Unit = {},
    ): RoomLink
}
