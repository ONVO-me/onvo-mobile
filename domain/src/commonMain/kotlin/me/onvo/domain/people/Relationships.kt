package me.onvo.domain.people

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf

/**
 * Whom this person follows, asked to follow or blocked in this session, by account id. A value
 * here wins over the one a row was loaded with, so a tap shows in every list at once.
 */
data class Relationships(
    val follows: PersistentMap<String, FollowState> = persistentMapOf(),
    /** Both answers are kept: an unblocked person must win over a row that still says blocked. */
    val blocks: PersistentMap<String, Boolean> = persistentMapOf(),
    /** Taken out of the viewer's followers in this session. */
    val removedFollowers: PersistentSet<String> = persistentSetOf(),
    /** A change for these accounts is on its way. */
    val busy: PersistentSet<String> = persistentSetOf(),
) {
    val blocked: Set<String> get() = blocks.filterValues { it }.keys

    fun follow(author: Author): FollowState = follows[author.id] ?: author.follow

    fun isBlocked(
        userId: String,
        loaded: Boolean = false,
    ): Boolean = blocks[userId] ?: loaded

    fun isBusy(userId: String): Boolean = userId in busy

    fun applyTo(author: Author): Author {
        val follow = follows[author.id] ?: return author
        return if (follow == author.follow && author.isFollowing != null) author else author.with(follow)
    }

    fun applyTo(profile: Profile): Profile {
        val next = follows[profile.id]?.let(profile::with) ?: profile
        val isBlocked = isBlocked(profile.id, profile.isBlocked)
        return if (isBlocked == next.isBlocked) next else next.copy(isBlocked = isBlocked)
    }
}
