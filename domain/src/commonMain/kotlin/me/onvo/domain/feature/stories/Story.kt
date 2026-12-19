package me.onvo.domain.feature.stories

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.common.PageCursor

data class Story(
    val id: String,
    val authorId: String,
    val authorUsername: String,
    /** Display name (RN shows this in the story header). Empty for the backend `self` story, which
     *  carries no user block — enriched from the signed-in user at the presentation layer. */
    val authorFullname: String = "",
    val authorAvatarUrl: String?,
    val createdAt: Instant,
    val expiresAt: Instant,
    val mediaUrl: String,
    val caption: String?,
    val likeCount: Int,
    val viewCount: Int,
    val viewerHasLiked: Boolean,
    val viewerHasViewed: Boolean,
    /** Backend relative-time label ("19h", "just now"). The stories wire sends this, NOT an instant,
     *  so the header shows it verbatim instead of computing from [createdAt]. */
    val relativeTime: String? = null,
)

/** Grouped per author for the carousel viewer. */
data class StoryGroup(
    val authorId: String,
    val authorUsername: String,
    val authorFullname: String = "",
    val authorAvatarUrl: String?,
    val stories: ImmutableList<Story>,
    val hasUnviewed: Boolean,
)

data class StoryFeed(
    val ownStories: ImmutableList<Story> = persistentListOf(),
    val followedStories: ImmutableList<StoryGroup> = persistentListOf(),
    /**
     * Whether another page of stories may exist (RN `stories.js`: the backend
     * `/v2/stories` sets `load == "done"` when the page is short). Drives the
     * horizontal strip + in-viewer load-more (offset pagination).
     */
    val hasMore: Boolean = false,
    val nextCursor: PageCursor? = null,
)

/**
 * One viewer of the signed-in user's own story — RN `UserStoryFooter` MenuViews row
 * (`{ id, image, fullname, is_liked, is_anon, time }`). [time] is the backend's relative label.
 * Anonymous viewers ([isAnonymous]) are shown but not tappable through to a profile.
 */
data class StoryViewer(
    val id: String,
    val fullname: String,
    val avatarUrl: String?,
    val isLiked: Boolean,
    val isAnonymous: Boolean,
    val time: String?,
    val username: String = "",
)

/**
 * One page of story viewers plus the authoritative [totalCount].
 *
 * RN parity (`UserStoryFooter` → `MenuViews`): the backend `/v2/stories/views` returns
 * `{ data: [...], count }` where `count` is the *total* viewer count (including anonymous viewers,
 * which are NOT included in `data`). RN's sheet header shows this `count`, so it must be surfaced
 * separately from [viewers] — a plain page of items would drop it.
 */
data class StoryViewersPage(
    val viewers: ImmutableList<StoryViewer>,
    val totalCount: Int,
    val nextCursor: PageCursor?,
    val hasMore: Boolean,
)
