package me.onvo.data.stories

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.people.affiliation
import me.onvo.data.people.author
import me.onvo.data.posts.gameCard
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StoryVideo
import me.onvo.domain.stories.StoryViewer
import me.onvo.domain.stories.VideoShare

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
        video = row("video")?.storyVideo(),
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
        canDelete = flag("can_delete", or = false),
    )
}

internal fun JsonRow.storyVideo(): StoryVideo? {
    val url = text("url") ?: return null
    return StoryVideo(
        url = url,
        lightUrl = text("light_url") ?: url,
        width = int("width") ?: 0,
        height = int("height") ?: 0,
        duration = double("duration") ?: 0.0,
        place = row("place")?.storyPlacement(),
        overlayUrl = text("overlay_url"),
    )
}

internal fun JsonRow.storyPlacement(): StoryPlacement = StoryPlacement(
    scale = double("scale") ?: 1.0,
    x = double("x") ?: 0.0,
    y = double("y") ?: 0.0,
    angle = double("angle") ?: 0.0,
)

internal fun StoryPlacement.body(): JsonObject = jsonBody(
    "scale" to scale,
    "x" to x,
    "y" to y,
    "angle" to angle,
)

internal fun VideoShare.body(): JsonObject = jsonBody(
    "upload_id" to uploadId,
    "poster_upload_id" to posterUploadId,
    "width" to width,
    "height" to height,
    "duration" to duration,
    "overlay_upload_id" to overlayUploadId,
    "place" to place?.body(),
)
