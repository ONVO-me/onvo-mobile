package me.onvo.play.voice

import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.contract.RoomVoiceChannel

/** A voice room with two seats, seen by `me`. */
fun voiceRoom(
    id: String = "room",
    revision: Int = 1,
    isOn: Boolean = true,
    channel: RoomVoiceChannel? = RoomVoiceChannel.Room,
    scope: String? = null,
    canSpeak: Boolean = true,
    range: Double? = null,
    status: RoomSnapshot.Status = RoomSnapshot.Status.Connected,
    selfID: String = "me",
) = RoomSnapshot(
    listing = RoomListing(id = id, name = "Room", capacity = 4, occupied = 2, playing = 2),
    voiceAvailable = true,
    voice = isOn,
    voiceRevision = revision,
    channels = RoomChannels(range = range),
    audience = RoomAudience(scope = scope, voice = channel, canSpeak = canSpeak),
    hostID = "ana",
    members = listOf(RoomMember(selfID), RoomMember("ana")),
    selfID = selfID,
    status = status,
)

fun grant(
    revision: Int = 1,
    publish: Boolean = true,
    bitrate: Int? = 64_000,
) = RoomVoiceAccess(url = "wss://voice.test", token = "token", revision = revision, publish = publish, audioBitrate = bitrate)
