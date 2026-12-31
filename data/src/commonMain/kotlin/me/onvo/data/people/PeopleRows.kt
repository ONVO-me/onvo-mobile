package me.onvo.data.people

import kotlinx.collections.immutable.toImmutableList
import me.onvo.data.account.profileLook
import me.onvo.data.api.JsonRow
import me.onvo.domain.people.Affiliation
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileSkin

/** The business that somebody belongs to. */
fun JsonRow.affiliation(): Affiliation = Affiliation(
    id = id("id") ?: missing("id"),
    username = string("username").orEmpty(),
    displayName = text("display_name"),
    avatarUrl = text("avatar_url"),
)

/** A person as every list, post, comment and message carries them. */
fun JsonRow.author(): Author = Author(
    id = id("id") ?: missing("id"),
    username = string("username").orEmpty(),
    displayName = string("display_name"),
    avatarUrl = text("avatar_url"),
    avatarUrlLarge = text("avatar_url_large"),
    isVerified = flag("is_verified", or = false),
    bio = string("bio"),
    country = text("country"),
    membershipBadge = text("membership_badge"),
    creatorBadge = text("creator_badge"),
    storyRing = text("story_ring"),
    badges = texts("badges").toImmutableList(),
    isBusiness = text("account_type") == "business",
    affiliation = row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
    isFollowing = flag("is_following"),
    followRequested = flag("follow_requested"),
    isPrivate = flag("is_private"),
)

/** `GET users/:id`. What the viewer has to do with the account stands in an object of its own. */
fun JsonRow.profile(): Profile {
    val viewer = row("viewer")
    val follow =
        FollowState.of(
            following = viewer?.flag("is_following") ?: false,
            requested = viewer?.flag("follow_requested") ?: false,
        )
    return Profile(
        author = author().with(follow),
        status = enum<Profile.Status>("status") ?: Profile.Status.Active,
        givenName = text("given_name"),
        gender = text("gender")?.takeIf { it == "male" || it == "female" },
        country = text("country"),
        tagline = text("tagline"),
        plusActive = flag("plus_active", or = false),
        profileLanguage = text("profile_language"),
        skin = ProfileSkin.of(text("profile_skin")) ?: ProfileSkin.Classic,
        look = row("profile_look")?.profileLook(),
        header = enum<ProfileHeader>("profile_header") ?: ProfileHeader.Game,
        headerUrl = text("header_url"),
        storyId = id("story_id"),
        createdAt = date("created_at"),
        links = list("links") { it.profileLink() }.toImmutableList(),
        counts =
            row("counts").let {
                Profile.Counts(it?.int("followers") ?: 0, it?.int("following") ?: 0, it?.int("posts") ?: 0)
            },
        isPrivate = flag("is_private", or = false),
        isBlocked = viewer?.flag("is_muted") ?: false,
    )
}

/** Null for a service this build does not know. */
fun JsonRow.profileLink(): ProfileLink? {
    val type = LinkType.of(string("type")) ?: return null
    return ProfileLink(id("id") ?: missing("id"), type, string("url") ?: missing("url"), text("title"))
}
