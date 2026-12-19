package me.onvo.domain.feature.feed

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class Post(
    val id: String,
    val authorId: String,
    val authorUsername: String,
    /**
     * Display name (RN `sender.fullname`). Optional because some backend
     * responses omit it on anonymous posts; renderers fall back to
     * [authorUsername] when null/blank. See `PostHeader.jsx:23, :94`.
     */
    val authorFullname: String?,
    val authorAvatarUrl: String?,
    val authorIsVerified: Boolean,
    val createdAt: Instant,
    val content: PostContent,
    val replyToId: String?,
    val originalPostId: String?, // set when this is a repost
    val engagement: PostEngagement,
    val viewerActions: ViewerActions,
    /**
     * Thread/root post id (RN `thread_id`). Needed to post a reply — onvo-api's
     * `/message/post` validates `post` (this thread id) against the parent
     * message (`id`). Null when the backend omits it.
     */
    val threadId: String? = null,
    /**
     * Anonymous author (RN `is_anon`). When true the post was sent as an
     * "ONVO Guest"; renderers suppress the author profile-tap and may show a
     * guest label instead of the real identity.
     */
    val isAnonymous: Boolean = false,
    /**
     * Platform moderation flag (backend `flagged`): true when the content was
     * auto-flagged as potentially harmful. Renderers blur it behind a warning
     * label until the viewer taps to reveal. [flaggedReason] carries the
     * human-readable category when the backend supplies one.
     */
    val flagged: Boolean = false,
    val flaggedReason: String? = null,
    /**
     * Thread-level repost summary (RN `thread.reposts`, rendered by
     * `RepostsPerview.jsx` + `PostFooter.jsx`). Non-null only when the backend
     * attached a `reposts` block to this thread (it omits it when there are no
     * reposters, or for logged-out viewers). When present it is AUTHORITATIVE
     * for the repost count + viewer-reposted flag (the per-node counts are not
     * populated on the timeline serializer).
     */
    val repostContext: RepostContext? = null,
    /**
     * Inline reply nodes shown UNDER the root in the feed (RN `ThreadItem.jsx`
     * maps `thread.content[1..]`). Empty for a standalone post. The full thread
     * (for the detail screen) still comes from [PostThread].
     */
    val replies: ImmutableList<Post> = persistentListOf(),
    val visibility: PostVisibility = PostVisibility.Public,
    /** Canonical server root marker; a parentless comment is still a comment. */
    val isRoot: Boolean = true,
    val question: Post? = null,
    val repostedBy: Reposter? = null,
    val repostedAt: Instant? = null,
    /** Recipient-authorized sender hint on anonymous replies/questions (Plus feature). */
    val senderHint: me.onvo.domain.feature.messaging.InboxSenderHint? = null,
)

/**
 * Thread-level repost aggregate (RN `getRepostsInfo()` → `thread.reposts`):
 * the authoritative repost count, whether the viewer reposted, and up to ~2
 * recent reposter cards rendered as the left-gutter avatar stack.
 */
data class RepostContext(
    val totalReposts: Int,
    val isReposted: Boolean,
    val reposters: ImmutableList<Reposter> = persistentListOf(),
)

/** One reposter card in the repost-context stack (RN `reposts.users[]`). */
data class Reposter(
    val id: String,
    val username: String,
    val avatarUrl: String?,
    val isVerified: Boolean,
)

sealed interface PostContent {
    data class Text(
        val text: String,
    ) : PostContent

    data class Media(
        val text: String?,
        val media: ImmutableList<PostMedia>,
    ) : PostContent

    data class Music(
        val text: String?,
        val track: TrackPreview,
    ) : PostContent

    data class Drawing(
        val text: String?,
        val imageUrl: String,
    ) : PostContent

    data class Code(
        val text: String?,
        val language: String,
        val code: String,
    ) : PostContent

    data class Repost(
        val text: String?,
        val originalPost: PostPreview,
    ) : PostContent

    /**
     * Movie / series preview card (RN `media_type == 'movie'`, rendered by
     * `components/media-pages/MoviesLayout.jsx`). Read-only display — the movie
     * title-detail screen is a deferred (provider-gated) feature.
     */
    data class Movie(
        val text: String?,
        val movie: MoviePreview,
    ) : PostContent
}

data class PostMedia(
    val url: String,
    val kind: MediaKind,
    val width: Int?,
    val height: Int?,
)

enum class MediaKind { Image, Video, Gif }

data class TrackPreview(
    val trackId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long,
)

data class PostPreview(
    val id: String,
    val authorUsername: String,
    val excerpt: String,
    val threadId: String? = null,
    val authorFullname: String? = null,
    val authorAvatarUrl: String? = null,
    val authorIsVerified: Boolean = false,
    val isAnonymous: Boolean = false,
    val content: PostContent? = null,
)

enum class PostVisibility { Public, Followers, Private }

data class PostViewCount(val id: String, val views: Int)

/**
 * Movie/series preview embedded in a post (RN `MoviesLayout.jsx`). Image URLs are
 * pre-resolved to absolute TMDB URLs at the data boundary. [rate] is the 0–10
 * vote average (RN shows `floor(rate*10)%`); [raters] is the vote count.
 */
data class MoviePreview(
    val id: String,
    val type: String, // "movie" | "series"
    val title: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val logoUrl: String?,
    val logoWidth: Int?,
    val logoHeight: Int?,
    val rate: Double,
    val raters: Int,
    val runtimeMinutes: Int?,
    val episodesCount: Int?,
    val overview: String,
)

data class PostEngagement(
    val likeCount: Int,
    val replyCount: Int,
    val repostCount: Int,
    val bookmarkCount: Int,
    val viewCount: Int,
)

data class ViewerActions(
    val liked: Boolean,
    val bookmarked: Boolean,
    val reposted: Boolean,
    val muted: Boolean,
)

/** Categories used by the Discovery tab. */
enum class PostCategory(val slug: String) {
    Technology("technology"), Business("business_finance"), Health("health"),
    Entertainment("entertainment"), Sports("sports"), Food("food"),
    Education("education"), Science("science"), Arts("arts_design"),
    Travel("travel"), Gaming("gaming"), Lifestyle("lifestyle");

    companion object {
        /** The discovery grid matches Swift Category.featured and the web FEATURED_CATEGORIES. */
        val featured = listOf(Technology, Business, Health, Entertainment, Sports, Food)
    }
}

/** Post thread (used by `:ui/feature/post-details`). */
data class PostThread(
    val root: Post,
    val replies: ImmutableList<Post> = persistentListOf(),
    val hasMoreReplies: Boolean = false,
    /**
     * Parent-context chain shown ABOVE the focused post (RN single-post
     * envelope `previous`). Ordered oldest→newest; empty for a top-level post.
     */
    val previous: ImmutableList<Post> = persistentListOf(),
)
