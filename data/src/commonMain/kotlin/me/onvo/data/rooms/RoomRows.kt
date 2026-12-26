package me.onvo.data.rooms

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.PreparedRoom
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomEntry
import me.onvo.domain.rooms.RoomInvite
import me.onvo.domain.rooms.RoomRoster

fun JsonRow.room(): Room = Room(
    id = string("id") ?: missing("id"),
    name = string("name") ?: missing("name"),
    capacity = int("capacity") ?: missing("capacity"),
    occupied = int("occupied") ?: missing("occupied"),
    playing = int("playing") ?: missing("playing"),
    listed = flag("listed", or = true),
    requiresApproval = flag("requiresApproval", or = false),
    requiresCode = flag("requiresCode", or = false),
    locked = flag("locked", or = false),
    // Servers from before this option let guests in.
    allowGuests = flag("allowGuests", or = true),
    creatorCountry = text("creatorCountry"),
    allowedCountries = texts("allowedCountries").toImmutableList(),
)

fun JsonRow.roomEntry(): RoomEntry = RoomEntry(
    game = string("game") ?: missing("game"),
    version = int("version") ?: missing("version"),
    room = row("room")?.room() ?: missing("room"),
)

fun JsonRow.profileRoom(): ProfileRoom = ProfileRoom(
    game = string("game") ?: missing("game"),
    hosting = flag("hosting", or = false),
    room = row("room")?.room() ?: missing("room"),
)

fun JsonRow.roomDetails(): RoomDetails = RoomDetails(
    room = room(),
    claimsSeat = flag("claimOwner", or = false),
    hostReturnAt = long("hostReturnAt")?.let(Instant::fromEpochMilliseconds),
    claimsAnonymously = flag("claimAnonymous", or = false),
    guestName = text("guestName"),
)

fun JsonRow.preparedRoom(): PreparedRoom = PreparedRoom(
    roomId = string("roomId") ?: missing("roomId"),
    claimSeconds = int("claim_seconds") ?: CLAIM_SECONDS,
)

fun JsonRow.roomBenefits(): RoomBenefits = RoomBenefits(
    tier = string("tier") ?: "free",
    voiceIncluded = flag("voiceIncluded", or = false),
    hostedRooms = int("hostedRooms") ?: missing("hostedRooms"),
    playSessions = int("playSessions") ?: missing("playSessions"),
    lifetimeSeconds = int("lifetimeSeconds"),
    prioritySeconds = int("prioritySeconds") ?: 0,
    audioBitrate = int("audioBitrate") ?: 0,
)

fun JsonRow.roomRoster(): RoomRoster = RoomRoster(
    hostId = string("hostId") ?: missing("hostId"),
    members = list("members") { it.rosterMember() }.toImmutableList(),
    creatorCountry = text("creatorCountry"),
    allowedCountries = texts("allowedCountries").toImmutableList(),
    chat = flag("chat", or = true),
    voice = flag("voice", or = false),
    voiceAvailable = flag("voiceAvailable", or = false),
    locked = flag("locked", or = false),
    listed = flag("listed", or = false),
    requiresApproval = flag("requiresApproval", or = false),
    // Missing means "not for you", which is not the same as "nobody waits".
    requests = if (get("requests") is JsonArray) list("requests") { it.rosterRequest() }.toImmutableList() else null,
    banned = if (get("banned") is JsonArray) texts("banned").toImmutableList() else null,
    expiresAt = row("policy")?.long("expiresAt"),
)

private fun JsonRow.rosterMember() = RoomRoster.Member(
    id = string("id") ?: missing("id"),
    country = text("country"),
    guest = flag("guest", or = false),
    anonymous = flag("anonymous", or = false),
    guestName = text("guestName"),
    spectator = flag("spectator", or = false),
    connected = flag("connected", or = true),
    ready = flag("ready", or = false),
    moderator = flag("moderator", or = false),
    textMuted = flag("textMuted", or = false),
    voiceMuted = flag("voiceMuted") ?: flag("muted", or = false),
)

private fun JsonRow.rosterRequest() = RoomRoster.Request(
    id = string("id") ?: missing("id"),
    member = string("member") ?: missing("member"),
    country = text("country"),
    guest = flag("guest", or = false),
    anonymous = flag("anonymous", or = false),
    guestName = text("guestName"),
    spectator = flag("spectator", or = false),
    expiresAt = long("expiresAt") ?: missing("expiresAt"),
)

fun JsonRow.roomInvite(): RoomInvite = RoomInvite(
    interested = flag("interested", or = false),
    count = int("count") ?: 0,
    owner = flag("owner", or = false),
    available = flag("available") ?: missing("available"),
    roomId = text("room_id"),
)

/** The body for a new room. The service has a default for everything that is left out. */
internal fun RoomOptions.json(): JsonObject = jsonBody(
    "name" to name.ifBlank { null },
    "capacity" to capacity,
    "listed" to listed,
    "requiresApproval" to requiresApproval,
    "code" to code,
    "allowGuests" to allowGuests,
    "allowedCountries" to allowedCountries.ifEmpty { null },
    // A hidden host is a choice that the form asks for, so nothing is said without it.
    "anonymous" to if (anonymous) true else null,
    "guestName" to guestName?.takeIf { anonymous },
    "chat" to chat,
    "voice" to voice,
    // One room for everybody is the default. Messages between two people have to be asked for.
    "channels" to if (direct) jsonBody("groups" to emptyList<String>(), "chat" to "room", "voice" to "room", "direct" to true) else null,
)

/** How long the service holds the seat of the host. */
private const val CLAIM_SECONDS = 120
