package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Who is in a room and what is allowed there, as its host or moderator sees it from outside the
 * player. It has no name and no capacity: keep the [Room] beside it.
 */
data class RoomRoster(
    val hostId: String,
    val members: ImmutableList<Member>,
    val creatorCountry: String? = null,
    val allowedCountries: ImmutableList<String> = persistentListOf(),
    val chat: Boolean = true,
    val voice: Boolean = false,
    val voiceAvailable: Boolean = false,
    val locked: Boolean = false,
    val listed: Boolean = false,
    val requiresApproval: Boolean = false,
    /** Only for people who may admit. */
    val requests: ImmutableList<Request>? = null,
    /** Seats. Only for the host. */
    val banned: ImmutableList<String>? = null,
    /** UTC milliseconds, or null without a scheduled end. */
    val expiresAt: Long? = null,
) {
    data class Member(
        /** The seat. New in every room. */
        val id: String,
        val country: String? = null,
        val guest: Boolean = false,
        val anonymous: Boolean = false,
        /** Chosen for this room. Newer servers send it. */
        val guestName: String? = null,
        val spectator: Boolean = false,
        val connected: Boolean = true,
        val ready: Boolean = false,
        val moderator: Boolean = false,
        val textMuted: Boolean = false,
        val voiceMuted: Boolean = false,
    ) {
        /** Only seats without a public profile have one. */
        val nickname: String? get() = if (guest || anonymous) guestName else null
    }

    data class Request(
        val id: String,
        val member: String,
        val country: String? = null,
        val guest: Boolean = false,
        val anonymous: Boolean = false,
        val guestName: String? = null,
        val spectator: Boolean = false,
        /** UTC milliseconds. */
        val expiresAt: Long,
    ) {
        val nickname: String? get() = if (guest || anonymous) guestName else null
    }
}
