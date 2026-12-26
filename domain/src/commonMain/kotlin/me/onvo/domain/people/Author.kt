package me.onvo.domain.people

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A person as every list, post, comment and message shows them. */
data class Author(
    val id: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    /** The larger companion of [avatarUrl]. Missing in older saved answers. */
    val avatarUrlLarge: String? = null,
    val isVerified: Boolean = false,
    val bio: String? = null,
    /** Only on a profile, when the person shows their country. */
    val country: String? = null,
    /** "plus" or "creator". Raw texts: the badge views decide what they can draw. */
    val membershipBadge: String? = null,
    /** The artwork a creator picked. */
    val creatorBadge: String? = null,
    /** Badges ONVO awarded. */
    val badges: ImmutableList<String> = persistentListOf(),
    /** Only lists that know the viewer say how the two are related. */
    val isFollowing: Boolean? = null,
    val followRequested: Boolean? = null,
    val isPrivate: Boolean? = null,
) {
    /** The label to show. Some people store "-" or "." because they want no name. */
    val name: String
        get() {
            val name = displayName?.trim().orEmpty()
            return if (name.any { it.isLetterOrDigit() || it.isSurrogate() }) name else username
        }

    val follow: FollowState get() = FollowState.of(following = isFollowing ?: false, requested = followRequested ?: false)

    /** The server puts a guest in place of an anonymous person. No profile is behind it. */
    val isGuest: Boolean get() = id.isEmpty() || id == GUEST_ID

    fun with(follow: FollowState): Author =
        copy(isFollowing = follow == FollowState.Following, followRequested = follow == FollowState.Requested)

    companion object {
        private const val GUEST_ID = "guest"

        /** The anonymous sender shown as "ONVO Guest" (never "Anonymous"). */
        val Guest = Author(id = GUEST_ID, username = "anon", displayName = "ONVO Guest")
    }
}

/** How the viewer stands to an account. */
enum class FollowState {
    None,
    Requested,
    Following,
    ;

    companion object {
        fun of(
            following: Boolean,
            requested: Boolean,
        ): FollowState = when {
            following -> Following
            requested -> Requested
            else -> None
        }
    }
}
