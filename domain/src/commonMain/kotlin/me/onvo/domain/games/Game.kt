package me.onvo.domain.games

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** The person or team behind a game. */
data class GameCreator(
    val id: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false,
    /** "plus" or "creator". Null without an active plan. */
    val membershipBadge: String? = null,
    /** Artwork a Creator member chose: creator, arcade, crown, play or plus. */
    val creatorBadge: String? = null,
    /** Awards given by ONVO: onvo, arcade, crown, play. */
    val badges: ImmutableList<String> = persistentListOf(),
    val isBusiness: Boolean = false,
    val affiliation: me.onvo.domain.people.Affiliation? = null,
)

/** A pinned game entry returned by `PUT games/{game}/pin`. */
data class GamePin(
    val game: String,
    val note: String? = null,
) {
    companion object {
        const val NOTE_LIMIT = 80
    }
}

/**
 * One published release: a Store card, a game page, or the page behind a private link.
 *
 * The app has one of these for each ID. Get it from [GamesRepository], so that a save or a vote
 * shows on every screen.
 */
data class Game(
    /** The Store ID, or `link_` and 40 hex digits. */
    val id: String,
    /** Grows with every release. Rooms and invitations belong to one of them. */
    val version: Int,
    /** The digest of the files, checked before every run. */
    val sha256: String = "",
    val manifest: GameManifest,
    val createdAt: Instant? = null,
    /** Set again by every release. Null behind a private link. */
    val publishedAt: Instant? = null,
    /** The published files. Missing on older releases. */
    val pageUrl: String? = null,
    /** The username of the creator. */
    val creator: String,
    val creatorProfile: GameCreator,
    /** The creator shows it first on their profile, with an optional short note. */
    val pinned: Boolean = false,
    val pinNote: String? = null,
    /** Only the server knows it, and only for a member. */
    val saved: Boolean? = null,
    /** Null behind a private link. */
    val plays: Int? = null,
    val ratingAverage: Double? = null,
    val ratingCount: Int = 0,
    /** Votes for 5, 4, 3, 2 and 1 stars, in that order. */
    val ratingDistribution: ImmutableList<Int>? = null,
    /** Counts nested replies and ones this viewer can not see. */
    val replyCount: Int = 0,
    /** Null means that the room service did not answer, not zero. */
    val publicRooms: Int? = null,
    /** Null means that the room service did not answer, not zero. */
    val playersOnline: Int? = null,
    /** "listed", "unlisted", or null on older responses. */
    val storeStatus: String? = null,
) {
    val title: String get() = manifest.title
    val description: String get() = manifest.description
    val category: GameCategory get() = manifest.category
    val online: Boolean get() = manifest.online
    val mode: GameMode get() = manifest.mode
    val linkAction: LinkAction get() = manifest.linkAction
    val isInteractive: Boolean get() = manifest.isInteractive
    val capacity: Int get() = manifest.capacity
    val minPlayers: Int get() = manifest.minPlayers
    val player: GamePlayerOptions get() = manifest.player
    val images: ImmutableList<String> get() = manifest.images
    val cover: String? get() = manifest.cover
    val isMultiplayer: Boolean get() = manifest.isMultiplayer
    val needsOthers: Boolean get() = manifest.needsOthers

    val isSaved: Boolean get() = saved == true

    /** Shared by its creator with a private link, not in the Store. */
    val isLink: Boolean get() = GameID.isLink(id)

    /** True for unlisted or non-store releases requiring a safety warning before launch. */
    val needsStoreWarning: Boolean get() = storeStatus != "listed" && (isLink || storeStatus != null)

    /** A signed-out visitor can play. A Store game lets guests in through its rooms only. */
    val allowsGuests: Boolean get() = manifest.guests && (isLink || manifest.online)

    /** Title and description in the language of the app. */
    fun text(language: String): GameText = manifest.text(language)

    /**
     * Shows a vote before the server answers. Rounded like the server does it, so that the next
     * refresh does not make the number jump.
     */
    fun replaceVote(
        old: Int?,
        new: Int?,
    ): Game {
        val votes = ratingDistribution?.takeIf { it.size == GameLimits.stars.last }?.toMutableList() ?: return this
        if (old != null && old in GameLimits.stars && votes[5 - old] > 0) votes[5 - old] -= 1
        if (new != null && new in GameLimits.stars) votes[5 - new] += 1
        val count = votes.sum()
        val sum = votes.withIndex().sumOf { (index, amount) -> amount.toLong() * (5 - index) }
        return copy(
            ratingDistribution = votes.toImmutableList(),
            ratingCount = count,
            ratingAverage = if (count == 0) null else ((20 * sum + count) / (2 * count)) / 10.0,
        )
    }
}
