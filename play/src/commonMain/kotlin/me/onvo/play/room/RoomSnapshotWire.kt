package me.onvo.play.room

import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomCollection
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomRates
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON

// The room as the service writes it. Fields that older servers leave out get their defaults,
// and words this version does not know are skipped instead of losing the room.

/** Null when the text is not a room. */
fun roomSnapshot(
    wire: RawJSON,
    selfID: String,
): RoomSnapshot? {
    val room = JSONSlices.orNull(wire) ?: return null
    return RoomSnapshot(
        listing = listing(room) ?: return null,
        policy = room.value("policy")?.let(::policy),
        rates = room.value("rates")?.let(::rates),
        collections = room.value("collections").list(::collection),
        requests = room.value("requests").list(::joinRequest),
        chat = room.value("chat")?.bool ?: true,
        voiceAvailable = room.value("voiceAvailable")?.bool ?: false,
        voice = room.value("voice")?.bool ?: false,
        voiceRevision = room.value("voiceRevision")?.int ?: 0,
        channels = room.value("channels")?.let(::channels) ?: RoomChannels(),
        audience = room.value("audience")?.let(::audience) ?: RoomAudience(),
        banned = room.value("banned").list { it.string },
        hostID = room.string("hostId") ?: return null,
        hostReturnAt = room.value("hostReturnAt")?.double,
        members = room.value("members")?.array?.mapNotNull(::member) ?: return null,
        state = room["state"] ?: RawJSON.Null,
        version = room.value("version")?.int ?: 0,
        selfID = selfID,
    )
}

private fun <T : Any> JSONValue?.list(item: (JSONValue) -> T?): List<T> = this?.array?.mapNotNull(item).orEmpty()

private fun JSONValue.flag(
    name: String,
    default: Boolean = false,
): Boolean = this[name]?.bool ?: default

private fun listing(room: JSONSlices): RoomListing? {
    val occupied = room.value("occupied")?.int ?: 0

    fun flag(name: String) = room.value(name)?.bool ?: false
    return RoomListing(
        id = room.string("id") ?: return null,
        name = room.string("name").orEmpty(),
        capacity = room.value("capacity")?.int ?: 0,
        occupied = occupied,
        playing = room.value("playing")?.int ?: occupied,
        listed = flag("listed"),
        requiresApproval = flag("requiresApproval"),
        requiresCode = flag("requiresCode"),
        locked = flag("locked"),
        allowGuests = room.value("allowGuests")?.bool,
        creatorCountry = room.string("creatorCountry"),
        allowedCountries = room.value("allowedCountries").list { it.string },
        hostReturnAt = room.value("hostReturnAt")?.double,
    )
}

private fun member(wire: JSONValue): RoomMember? = RoomMember(
    id = wire["id"]?.string ?: return null,
    country = wire["country"]?.string,
    guest = wire.flag("guest"),
    anonymous = wire["anonymous"]?.bool,
    guestName = wire["guestName"]?.string,
    ownerId = wire["ownerId"]?.string.orEmpty(),
    spectator = wire.flag("spectator"),
    role = wire["role"]?.string,
    connected = wire.flag("connected"),
    ready = wire.flag("ready"),
    muted = wire.flag("muted"),
    moderator = wire.flag("moderator"),
    textMuted = wire.flag("textMuted"),
    voiceMuted = wire.flag("voiceMuted"),
    group = wire["group"]?.string,
    permissions = permissions(wire),
)

internal fun joinRequest(wire: JSONValue): RoomJoinRequest? = RoomJoinRequest(
    id = wire["id"]?.string ?: return null,
    member = wire["member"]?.string ?: return null,
    country = wire["country"]?.string,
    guest = wire.flag("guest"),
    anonymous = wire["anonymous"]?.bool,
    guestName = wire["guestName"]?.string,
    spectator = wire.flag("spectator"),
    expiresAt = wire["expiresAt"]?.double ?: return null,
)

private fun permissions(wire: JSONValue): List<RoomPermission> = wire["permissions"].list { RoomPermission.of(it.string) }

private fun group(wire: JSONValue): RoomGroup? {
    val id = wire["id"]?.string ?: return null
    return RoomGroup(id, wire["label"]?.string ?: id)
}

private fun channels(wire: JSONValue) = RoomChannels(
    groups = wire["groups"].list(::group),
    chat = RoomChannels.Chat.of(wire["chat"]?.string) ?: RoomChannels.Chat.Room,
    voice = RoomChannels.Voice.of(wire["voice"]?.string) ?: RoomChannels.Voice.Room,
    direct = wire.flag("direct"),
    range = wire["range"]?.double,
)

private fun audience(wire: JSONValue) = RoomAudience(
    managed = wire.flag("managed"),
    group = wire["group"]?.let(::group),
    scope = wire["scope"]?.string,
    roomChat = wire.flag("roomChat", default = true),
    groupChat = wire.flag("groupChat"),
    direct = wire.flag("direct", default = true),
    canChat = wire.flag("canChat", default = true),
    voice = RoomVoiceChannel.of(wire["voice"]?.string),
    canSpeak = wire.flag("canSpeak"),
    permissions = permissions(wire),
    rulesOnly = wire.flag("rulesOnly"),
)

private fun rates(wire: JSONValue): RoomRates? = RoomRates(
    playerHz = wire["playerHz"]?.double ?: return null,
    roomHz = wire["roomHz"]?.double ?: return null,
    playerEvents = wire["playerEvents"]?.double ?: 0.0,
    roomEvents = wire["roomEvents"]?.double ?: 0.0,
)

private fun policy(wire: JSONValue): RoomPolicy? = RoomPolicy(
    voiceIncluded = wire.flag("voiceIncluded"),
    tier = wire["tier"]?.string ?: return null,
    expiresAt = wire["expiresAt"]?.double,
    audioBitrate = wire["audioBitrate"]?.int ?: 40_000,
    warningSeconds = wire["warningSeconds"]?.double ?: 300.0,
)

private fun collection(wire: JSONValue): RoomCollection? = RoomCollection(
    name = wire["name"]?.string ?: return null,
    write = RoomCollection.Writers.of(wire["write"]?.string) ?: return null,
)
