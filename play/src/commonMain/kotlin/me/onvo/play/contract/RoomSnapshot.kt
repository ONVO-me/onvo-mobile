package me.onvo.play.contract

import me.onvo.play.json.RawJSON

/** The room as this seat sees it. A value: every change produces a new one. */
data class RoomSnapshot(
    val listing: RoomListing,
    val policy: RoomPolicy? = null,
    val rates: RoomRates? = null,
    val collections: List<RoomCollection> = emptyList(),
    /** People waiting for approval. Empty unless this seat may admit them. */
    val requests: List<RoomJoinRequest> = emptyList(),
    val chat: Boolean = true,
    val voiceAvailable: Boolean = false,
    val voice: Boolean = false,
    /** Changes when the media room is replaced. Voice reconnects with a new grant. */
    val voiceRevision: Int = 0,
    val channels: RoomChannels = RoomChannels(),
    val audience: RoomAudience = RoomAudience(),
    /** Seats the host has banned. Only the host receives them. */
    val banned: List<String> = emptyList(),
    val hostID: String,
    /** UTC milliseconds until which the seat of an absent host is held. */
    val hostReturnAt: Double? = null,
    val members: List<RoomMember>,
    /** The game's own world, opaque to the app. */
    val state: RawJSON = RawJSON.Null,
    val version: Int = 0,
    val selfID: String,
    val status: Status = Status.Connected,
    /** Why the room closed. */
    val reason: String? = null,
) {
    enum class Status(
        val wire: String,
    ) {
        Connected("connected"),
        Reconnecting("reconnecting"),
        Closed("closed"),
    }

    val id: String get() = listing.id
    val name: String get() = listing.name
    val me: RoomMember? get() = member(selfID)
    val isHost: Boolean get() = hostID == selfID

    /** Players with a seat, connected or held. */
    val seats: List<RoomMember> get() = members.filter { !it.spectator }
    val spectators: List<RoomMember> get() = members.filter { it.spectator }
    val connectedPlayers: Int get() = members.count { it.connected && !it.spectator }

    /** Voice is on and this seat belongs to an audio channel. */
    val isAudible: Boolean get() = voice && audience.voice != null

    fun member(seat: String): RoomMember? = members.firstOrNull { it.id == seat }

    fun can(permission: RoomPermission): Boolean = isHost || permission in audience.permissions
}
