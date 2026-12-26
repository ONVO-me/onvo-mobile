package me.onvo.design.badges

import androidx.compose.runtime.Immutable

/** The artwork of a seal next to a name. */
enum class BadgeArtwork(
    val wireName: String,
) {
    Plus("plus"),
    Creator("creator"),
    Onvo("onvo"),
    Arcade("arcade"),
    Crown("crown"),
    Play("play"),
    ;

    companion object {
        /** Null for names from a newer server. */
        fun of(name: String?): BadgeArtwork? = entries.firstOrNull { it.wireName == name }
    }
}

enum class BadgeMeaning(
    val key: String,
) {
    Plus("badge.plus"),
    Creator("badge.creator"),
    Onvo("badge.onvo"),
    Arcade("badge.arcade"),
    Crown("badge.crown"),
    Play("badge.play"),
    Verified("badge.verified"),
}

/**
 * One seal and what it says about the account. The two differ: a creator picks the artwork, and it
 * still means "verified game creator".
 */
@Immutable
data class BadgeMark(
    val artwork: BadgeArtwork,
    val meaning: BadgeMeaning,
) {
    /** A seal with its own meaning. */
    constructor(artwork: BadgeArtwork) : this(artwork, BadgeMeaning.valueOf(artwork.name))

    companion object {
        val Verified = BadgeMark(BadgeArtwork.Plus, BadgeMeaning.Verified)

        /**
         * The seals of an account, in order:
         *
         * 1. The seals the server lists in `badges`.
         * 2. The seal of the membership. Creators may have picked other artwork for theirs.
         * 3. An account that is only verified gets the check, without claiming a paid plan.
         *
         * @param membership `membership_badge`, "plus" or "creator".
         * @param creatorStyle `creator_badge`, the artwork a creator picked.
         * @param badges `badges`. Names from a newer server are skipped.
         * @param hasPlus `plus_active`, for responses without `membership_badge`.
         */
        fun marks(
            membership: String? = null,
            creatorStyle: String? = null,
            badges: List<String> = emptyList(),
            hasPlus: Boolean = false,
            isVerified: Boolean = false,
        ): List<BadgeMark> {
            val tier = BadgeArtwork.of(membership ?: if (hasPlus) "plus" else null)
            // Only the server can give the staff seal.
            val picked = BadgeArtwork.of(creatorStyle)?.takeIf { it != BadgeArtwork.Onvo }
            val own = if (tier == BadgeArtwork.Creator) picked ?: BadgeArtwork.Creator else tier
            val artworks = (badges.map { BadgeArtwork.of(it) } + own).filterNotNull().distinct()
            if (artworks.isEmpty()) return if (isVerified) listOf(Verified) else emptyList()
            return artworks.map {
                if (it == own && tier == BadgeArtwork.Creator) BadgeMark(it, BadgeMeaning.Creator) else BadgeMark(it)
            }
        }
    }
}
