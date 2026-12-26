package me.onvo.play.session

import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomRates
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.RawJSON

/**
 * What a game may know about its session. The keys, their order and the difference between a
 * missing value and `null` are those of the browser player.
 */
internal object GameView {
    class Solo(
        val session: String,
        val seat: String,
        val isEntering: Boolean,
        /** Plays openly with an account. Someone who hid it is not told on. */
        val isSignedIn: Boolean = false,
        /** The nickname from the last room. */
        val name: String? = null,
        val leaveReason: String?,
        val save: RawJSON?,
        val version: Int,
    )

    fun json(solo: Solo): RawJSON {
        val seat = RawJSON.of(solo.seat)
        return RawJSON.objectOf(
            "session" to RawJSON.of(solo.session),
            "roomId" to RawJSON.Null,
            "connection" to RawJSON.of(if (solo.isEntering) "joining" else "solo"),
            "leaveReason" to solo.leaveReason?.let { RawJSON.of(it) },
            "group" to RawJSON.Null,
            "groupScope" to RawJSON.Null,
            "voiceRange" to RawJSON.Null,
            "rulesOnly" to RawJSON.of(false),
            "owners" to RawJSON.objectOf(),
            "soloProfile" to RawJSON.of(solo.isSignedIn),
            "names" to RawJSON.objectOf(listOfNotNull(solo.name?.let { solo.seat to RawJSON.of(it) })),
            "countries" to RawJSON.objectOf(),
            "creatorCountry" to RawJSON.Null,
            "allowedCountries" to RawJSON.arrayOf(emptyList()),
            "collections" to RawJSON.arrayOf(emptyList()),
            "self" to seat,
            "host" to seat,
            "players" to RawJSON.arrayOf(listOf(seat)),
            "seats" to RawJSON.arrayOf(listOf(seat)),
            "data" to (solo.save ?: RawJSON.Null),
            "version" to RawJSON.of(solo.version),
            "online" to RawJSON.of(false),
            "connected" to RawJSON.of(!solo.isEntering),
        )
    }

    fun json(
        room: RoomSnapshot,
        session: String,
    ): RawJSON {
        val seats = room.seats

        fun bySeat(value: (RoomMember) -> RawJSON) = RawJSON.objectOf(room.members.map { it.id to value(it) })
        return RawJSON.objectOf(
            "session" to RawJSON.of(session),
            "roomId" to RawJSON.of(room.id),
            "connection" to RawJSON.of(room.status.wire),
            "hostReturnAt" to room.hostReturnAt?.let { RawJSON.of(it) },
            "group" to
                (
                    room.audience.group?.let { RawJSON.objectOf("id" to RawJSON.of(it.id), "label" to RawJSON.of(it.label)) }
                        ?: RawJSON.Null
                ),
            "groupScope" to text(room.audience.scope),
            "voiceRange" to (
                room.channels.range
                    ?.takeIf { room.voice }
                    ?.let { RawJSON.of(it) } ?: RawJSON.Null
            ),
            "rulesOnly" to RawJSON.of(room.audience.rulesOnly),
            "rates" to room.rates?.let(::rates),
            // Null means a room without an end. Without a policy nothing is known.
            "roomExpiresAt" to room.policy?.let { policy -> policy.expiresAt?.let { RawJSON.of(it) } ?: RawJSON.Null },
            "owners" to bySeat { RawJSON.of(it.ownerId) },
            "identities" to bySeat { RawJSON.of(identity(it)) },
            "names" to RawJSON.objectOf(room.members.mapNotNull { member -> member.nickname?.let { member.id to RawJSON.of(it) } }),
            "countries" to bySeat { text(it.country) },
            "creatorCountry" to text(room.listing.creatorCountry),
            "allowedCountries" to RawJSON.arrayOf(room.listing.allowedCountries.map { RawJSON.of(it) }),
            "collections" to
                RawJSON.arrayOf(
                    room.collections.map { RawJSON.objectOf("name" to RawJSON.of(it.name), "write" to RawJSON.of(it.write.wire)) },
                ),
            "self" to RawJSON.of(room.selfID),
            "host" to RawJSON.of(room.hostID),
            "players" to RawJSON.arrayOf(seats.filter { it.connected }.map { RawJSON.of(it.id) }),
            "seats" to RawJSON.arrayOf(seats.map { RawJSON.of(it.id) }),
            "data" to room.state,
            "version" to RawJSON.of(room.version),
            "online" to RawJSON.of(true),
            "connected" to RawJSON.of(room.status == RoomSnapshot.Status.Connected),
        )
    }

    /**
     * Whether the game hears about a change. Requests, moderation, mutes and readiness are the
     * player's business and would only make games redraw.
     */
    fun isNews(
        new: RoomSnapshot,
        old: RoomSnapshot,
    ): Boolean = new.version != old.version ||
        new.status != old.status ||
        new.hostID != old.hostID ||
        new.hostReturnAt != old.hostReturnAt ||
        new.listing.allowedCountries != old.listing.allowedCountries ||
        new.audience.scope != old.audience.scope ||
        new.audience.group?.label != old.audience.group?.label ||
        new.audience.rulesOnly != old.audience.rulesOnly ||
        new.channels.range != old.channels.range ||
        new.members.size != old.members.size ||
        new.members.indices.any { !looksSame(new.members[it], old.members[it]) }

    private fun looksSame(
        new: RoomMember,
        old: RoomMember,
    ) = new.id == old.id && new.connected == old.connected && new.spectator == old.spectator && new.country == old.country

    private fun identity(member: RoomMember) = when {
        member.anonymous == true -> "anonymous"
        member.guest -> "guest"
        else -> "public"
    }

    private fun text(value: String?) = value?.let { RawJSON.of(it) } ?: RawJSON.Null

    private fun rates(rates: RoomRates) = RawJSON.objectOf(
        "playerHz" to RawJSON.of(rates.playerHz),
        "roomHz" to RawJSON.of(rates.roomHz),
        "playerEvents" to RawJSON.of(rates.playerEvents),
        "roomEvents" to RawJSON.of(rates.roomEvents),
    )
}
