package me.onvo.play.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire types of the play protocol, v1. Property names follow the service.

@Serializable
enum class RoomPermission(
    val wire: String,
) {
    @SerialName("admit")
    Admit("admit"),

    @SerialName("lock")
    Lock("lock"),

    @SerialName("mute")
    Mute("mute"),

    @SerialName("kick")
    Kick("kick"),

    @SerialName("ban")
    Ban("ban"),

    @SerialName("assign")
    Assign("assign"),
    ;

    companion object {
        fun of(wire: String?): RoomPermission? = entries.firstOrNull { it.wire == wire }
    }
}

@Serializable
data class RoomGroup(
    val id: String,
    val label: String,
)

@Serializable
data class RoomChannels(
    val groups: List<RoomGroup> = emptyList(),
    val chat: Chat = Chat.Room,
    val voice: Voice = Voice.Room,
    val direct: Boolean = false,
    /** Hearing distance in game units. Null when distance does not matter. */
    val range: Double? = null,
) {
    @Serializable
    enum class Chat(
        val wire: String,
    ) {
        @SerialName("room")
        Room("room"),

        @SerialName("group")
        Group("group"),

        @SerialName("both")
        Both("both"),
        ;

        companion object {
            fun of(wire: String?): Chat? = entries.firstOrNull { it.wire == wire }
        }
    }

    @Serializable
    enum class Voice(
        val wire: String,
    ) {
        @SerialName("room")
        Room("room"),

        @SerialName("group")
        Group("group"),

        @SerialName("choice")
        Choice("choice"),
        ;

        companion object {
            fun of(wire: String?): Voice? = entries.firstOrNull { it.wire == wire }
        }
    }
}

@Serializable
enum class RoomVoiceChannel(
    val wire: String,
) {
    @SerialName("room")
    Room("room"),

    @SerialName("group")
    Group("group"),
    ;

    companion object {
        fun of(wire: String?): RoomVoiceChannel? = entries.firstOrNull { it.wire == wire }
    }
}

/** What this seat may do right now. Private groups never appear in the roster. */
data class RoomAudience(
    val managed: Boolean = false,
    val group: RoomGroup? = null,
    /** Changes with every group change. Group traffic from an older scope is refused. */
    val scope: String? = null,
    val roomChat: Boolean = true,
    val groupChat: Boolean = false,
    val direct: Boolean = true,
    val canChat: Boolean = true,
    val voice: RoomVoiceChannel? = null,
    val canSpeak: Boolean = false,
    val permissions: List<RoomPermission> = emptyList(),
    /** The game runs on server rules only, so the page may not send events. */
    val rulesOnly: Boolean = false,
)

data class RoomMember(
    /** The seat. New in every room. */
    val id: String,
    val country: String? = null,
    val guest: Boolean = false,
    val anonymous: Boolean? = null,
    /** Chosen for this room by a guest or by someone who hides their account. Newer servers have it. */
    val guestName: String? = null,
    /** The same person keeps one owner ID in this room across seats. */
    val ownerId: String = "",
    val spectator: Boolean = false,
    val role: String? = null,
    val connected: Boolean = true,
    val ready: Boolean = false,
    val muted: Boolean = false,
    val moderator: Boolean = false,
    val textMuted: Boolean = false,
    val voiceMuted: Boolean = false,
    val group: String? = null,
    val permissions: List<RoomPermission> = emptyList(),
) {
    /** Only seats without a public profile have one. */
    val nickname: String? get() = guestName?.takeIf { it.isNotEmpty() && (guest || anonymous == true) }
}

/** A room as strangers see it. */
@Serializable
data class RoomListing(
    val id: String,
    val name: String,
    val capacity: Int,
    val occupied: Int,
    /** Connected players, without spectators and held seats. */
    val playing: Int,
    val listed: Boolean = true,
    val requiresApproval: Boolean = false,
    val requiresCode: Boolean = false,
    val locked: Boolean = false,
    val allowGuests: Boolean? = null,
    val creatorCountry: String? = null,
    val allowedCountries: List<String> = emptyList(),
    /** Only this login can take back a prepared or disconnected host seat. */
    val claimOwner: Boolean? = null,
    val hostReturnAt: Double? = null,
    /** The seat that waits for its owner was reserved without their profile. */
    val claimAnonymous: Boolean? = null,
    /** The nickname of that seat. */
    val guestName: String? = null,
)

data class RoomJoinRequest(
    val id: String,
    val member: String,
    val country: String? = null,
    val guest: Boolean = false,
    val anonymous: Boolean? = null,
    val guestName: String? = null,
    val spectator: Boolean = false,
    /** UTC milliseconds. */
    val expiresAt: Double,
) {
    val nickname: String? get() = guestName?.takeIf { it.isNotEmpty() && (guest || anonymous == true) }
}

@Serializable
data class RoomRates(
    val playerHz: Double,
    val roomHz: Double,
    val playerEvents: Double,
    val roomEvents: Double,
)

data class RoomPolicy(
    val voiceIncluded: Boolean,
    val tier: String,
    /** UTC milliseconds, or null without a scheduled end. */
    val expiresAt: Double? = null,
    val audioBitrate: Int = 40_000,
    val warningSeconds: Double = 300.0,
)

@Serializable
data class RoomBenefits(
    val tier: String,
    val audioBitrate: Int,
    val voiceIncluded: Boolean,
    val hostedRooms: Int,
    val playSessions: Int,
    val lifetimeSeconds: Double? = null,
    val prioritySeconds: Double,
    val rates: RoomRates,
)

data class RoomCollection(
    val name: String,
    val write: Writers,
) {
    enum class Writers(
        val wire: String,
    ) {
        Owner("owner"),
        All("all"),
        Host("host"),
        Player("player"),
        Group("group"),
        ;

        companion object {
            fun of(wire: String?): Writers? = entries.firstOrNull { it.wire == wire }
        }
    }
}

/** The public profile behind a seat. Anonymous players and guests have none. */
@Serializable
data class RoomPerson(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("membership_badge") val membershipBadge: String? = null,
    @SerialName("creator_badge") val creatorBadge: String? = null,
    val badges: List<String>? = null,
)

@Serializable
data class RoomSeatProfile(
    val seat: String,
    val profile: RoomPerson,
)

/** What the host chose for a new room. A null value is left to the service. */
@Serializable
data class RoomOptions(
    /** Keep my rights and hide my profile in this room. */
    val anonymous: Boolean? = null,
    /** See `RoomNickname`. Only without a profile. */
    val guestName: String? = null,
    val allowGuests: Boolean? = null,
    val allowedCountries: List<String>? = null,
    val name: String? = null,
    val capacity: Int? = null,
    val listed: Boolean? = null,
    val requiresApproval: Boolean? = null,
    val code: String? = null,
    val chat: Boolean? = null,
    val voice: Boolean? = null,
    val channels: RoomChannels? = null,
)

@Serializable
data class RoomJoinOptions(
    val anonymous: Boolean? = null,
    /** See `RoomNickname`. Only without a profile. */
    val guestName: String? = null,
    val code: String? = null,
    val spectator: Boolean? = null,
)

/** A 45-second media grant. It never reaches the game page. */
@Serializable
data class RoomVoiceAccess(
    val url: String,
    val token: String,
    val revision: Int,
    val publish: Boolean,
    val audioBitrate: Int? = null,
) {
    override fun toString(): String = "RoomVoiceAccess(revision=$revision, publish=$publish)"
}

sealed interface RoomChatTarget {
    data object Room : RoomChatTarget

    data object Group : RoomChatTarget

    /** One seat. */
    data class Direct(
        val seat: String,
    ) : RoomChatTarget
}

data class RoomChatMessage(
    val id: String,
    val from: String,
    val text: String,
    val target: RoomChatTarget,
)

data class RoomDataChange(
    val collection: String,
    val key: String,
    val revision: String? = null,
)

/** A newer build is live. With [reloadAt] the game restarts for everyone at that time. */
data class ReleaseNotice(
    val version: Int,
    /** UTC milliseconds. */
    val reloadAt: Double? = null,
)
