package me.onvo.data.stories

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import me.onvo.data.api.JsonRow
import me.onvo.data.people.affiliation
import me.onvo.data.people.author
import me.onvo.data.posts.gameCard
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment
import me.onvo.domain.stories.StoryViewer

/**
 * The author stands flat in the row.
 *
 * @param guestAvatar what the server puts where a story has no picture.
 */
fun JsonRow.story(guestAvatar: String? = null): Story {
    val game = row("media")?.gameCard()
    return Story(
        id = id("id") ?: missing("id"),
        user =
            Author(
                id = id("user_id") ?: missing("user_id"),
                username = string("username").orEmpty(),
                displayName = string("display_name"),
                avatarUrl = text("avatar_url"),
                avatarUrlLarge = text("avatar_url_large"),
                isVerified = flag("is_verified", or = false),
                membershipBadge = text("membership_badge"),
                creatorBadge = text("creator_badge"),
                storyRing = text("story_ring"),
                badges = texts("badges").toImmutableList(),
                isBusiness = text("account_type") == "business",
                affiliation = row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
            ),
        imageUrl = text("image_url")?.takeUnless { it == guestAvatar || NOBODY in it },
        game = game,
        caption = text("caption"),
        createdAt = date("created_at") ?: Instant.DISTANT_PAST,
        expiresAt = date("expires_at"),
        seen = flag("seen", or = false),
        likes = int("likes_count") ?: 0,
        liked = flag("liked", or = false),
        views = int("viewers_count") ?: 0,
    )
}

/** The usual guest avatar, for as long as the server has not said which one it uses. */
private const val NOBODY = "gravatar.com/avatar/00000000000000000000000000000000"

/** One story, and all that run of the same person. */
internal class StorySeries(
    val story: Story,
    /** Empty when the story itself has ended. */
    val series: List<Story>,
)

internal fun JsonRow.storySeries(guestAvatar: String?) = StorySeries(story(guestAvatar), list("series") { it.story(guestAvatar) })

/** A guest has no id. */
fun JsonRow.storyViewer(): StoryViewer {
    val likedAt = date("liked_at")
    return StoryViewer(
        user = if (id("id") == null) null else author(),
        liked = likedAt != null || flag("liked", or = false),
        viewedAt = date("viewed_at") ?: likedAt ?: Instant.DISTANT_PAST,
    )
}

fun JsonRow.storyComment(): StoryComment {
    val isAnonymous = flag("is_anonymous", or = false)
    return StoryComment(
        id = id("id") ?: missing("id"),
        author = row("author")?.takeIf { !isAnonymous && it.id("id") != null }?.author() ?: Author.Guest,
        body = string("body").orEmpty(),
        createdAt = date("created_at") ?: Instant.DISTANT_PAST,
        likes = int("likes") ?: 0,
        liked = flag("liked", or = false),
        replies = list("replies") { it.storyComment() }.toImmutableList(),
        isAnonymous = isAnonymous,
    )
}
