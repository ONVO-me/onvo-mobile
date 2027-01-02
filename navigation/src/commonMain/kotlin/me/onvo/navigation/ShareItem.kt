package me.onvo.navigation

import kotlinx.serialization.Serializable

/**
 * Something with an address or a picture of its own that people take out of the app.
 * [Sheet.Share] shows it. Games have [Sheet.ShareGame].
 */
@Serializable
data class ShareItem(
    val kind: Kind,
    /** Whose name stands on the preview and on the picture. Never the sender of a question. */
    val author: SharePerson,
    /** Null for a question, which is shared only as a picture. */
    val url: String? = null,
    /** The post, the answer or the bio. */
    val text: String? = null,
    val question: String? = null,
    /** The picture of a story, for the preview. */
    val picture: String? = null,
    /** Who can open [url] when it is not everybody. The sheet says so. */
    val audience: Audience? = null,
    /** True when the signed-in member is sharing their own profile. */
    val isOwn: Boolean = false,
) {
    @Serializable
    enum class Kind { Post, Profile, MessageLink, Question, Story }

    @Serializable
    enum class Audience { Members, Followers }
}

/** What a preview or a picture shows of somebody. */
@Serializable
data class SharePerson(
    val username: String,
    val name: String = username,
    val avatarUrl: String? = null,
    val avatarUrlLarge: String? = null,
    val isVerified: Boolean = false,
    /** "plus" or "creator". */
    val membershipBadge: String? = null,
    val creatorBadge: String? = null,
    val badges: List<String> = emptyList(),
    /** An anonymous person. There is a picture for all of them and no profile. */
    val isGuest: Boolean = false,
)
