package me.onvo.domain.people

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** How the page of an account is drawn. */
enum class ProfileSkin(
    val wire: String,
) {
    Classic("classic"),
    Gamer("gamer"),
}

/** What stands at the top of a profile. */
enum class ProfileHeader(
    val wire: String,
) {
    None("none"),

    /** The first game of the account. */
    Game("game"),
    Image("image"),
}

data class Profile(
    /** The person as lists show them, with the relationship filled in. */
    val author: Author,
    val status: Status = Status.Active,
    val givenName: String? = null,
    val country: String? = null,
    val tagline: String? = null,
    val plusActive: Boolean = false,
    val skin: ProfileSkin = ProfileSkin.Classic,
    val header: ProfileHeader = ProfileHeader.Game,
    val headerUrl: String? = null,
    val smallAvatar: Boolean = false,
    /** A story the viewer can open. */
    val storyId: String? = null,
    val createdAt: Instant? = null,
    val links: ImmutableList<ProfileLink> = persistentListOf(),
    val counts: Counts = Counts(),
    val isPrivate: Boolean = false,
    /** The viewer blocked this account. The API calls it muted. */
    val isBlocked: Boolean = false,
) {
    enum class Status { Active, Suspended, Deactivated, Deleted }

    data class Counts(
        val followers: Int = 0,
        val following: Int = 0,
        /** Own posts and answers. */
        val posts: Int = 0,
    )

    /** What the viewer gets to see below the header. */
    enum class Access { Open, Blocked, Locked, Requested }

    val id: String get() = author.id
    val username: String get() = author.username
    val name: String get() = author.name
    val avatarUrl: String? get() = author.avatarUrl
    val avatarUrlLarge: String? get() = author.avatarUrlLarge
    val isVerified: Boolean get() = author.isVerified
    val bio: String? get() = author.bio
    val follow: FollowState get() = author.follow
    val isAvailable: Boolean get() = status == Status.Active

    fun access(isSelf: Boolean): Access = when {
        isSelf -> Access.Open
        isBlocked -> Access.Blocked
        !isPrivate || follow == FollowState.Following -> Access.Open
        follow == FollowState.Requested -> Access.Requested
        else -> Access.Locked
    }

    /** Shows a tap at once, and the answer of the server after it. */
    fun with(next: FollowState): Profile {
        if (next == follow) return this
        val change =
            when {
                next == FollowState.Following -> 1
                follow == FollowState.Following -> -1
                else -> 0
            }
        return copy(
            author = author.with(next),
            counts = counts.copy(followers = (counts.followers + change).coerceAtLeast(0)),
            // Only private accounts answer with a request.
            isPrivate = isPrivate || next == FollowState.Requested,
        )
    }
}
