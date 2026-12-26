package me.onvo.feature.player

import me.onvo.feature.player.session.PlayPreferences
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot

/** Rooms for tests: Ana hosts, Ben moderates, Cleo plays. */
object Treehouse {
    val people = listOf(RoomMember("ana"), RoomMember("ben", moderator = true), RoomMember("cleo"))

    fun listing(
        id: String = "room",
        occupied: Int = 3,
        capacity: Int = 8,
    ) = RoomListing(id, "Treehouse", capacity, occupied, playing = occupied)

    fun snapshot(
        me: String = "ana",
        audience: RoomAudience = RoomAudience(),
        channels: RoomChannels = RoomChannels(),
        members: List<RoomMember> = people,
        voice: Boolean = false,
        voiceAvailable: Boolean = false,
        policy: RoomPolicy? = null,
        status: RoomSnapshot.Status = RoomSnapshot.Status.Connected,
        id: String = "room",
    ) = RoomSnapshot(
        listing = listing(id),
        policy = policy,
        voiceAvailable = voiceAvailable,
        voice = voice,
        channels = channels,
        audience = audience,
        hostID = "ana",
        members = members,
        selfID = me,
        status = status,
    )
}

class TestPreferences : PlayPreferences {
    private val values = mutableMapOf<String, String>()

    override fun get(key: String): String? = values[key]

    override fun set(
        key: String,
        value: String?,
    ) {
        if (value == null) values -= key else values[key] = value
    }
}
