package me.onvo.data.posts

import kotlin.math.truncate
import kotlin.time.Instant
import me.onvo.data.api.JsonRow
import me.onvo.data.people.author
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.Liker
import me.onvo.domain.posts.LinkPreview
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.posts.PostShareLink
import me.onvo.domain.posts.Reposter

/** Posts, answers, comments and quotes share one shape in feeds, threads and profiles. */
fun JsonRow.post(): Post = Post(
    id = id("id") ?: missing("id"),
    postId = id("post_id"),
    parentId = id("parent_message_id"),
    quoteId = id("quote_message_id"),
    body = string("body"),
    media = postMedia(),
    isAnonymous = flag("is_anonymous", or = false),
    isComment = flag("is_root") == false,
    audience = PostAudience.of(text("visibility")),
    isFlagged = flag("flagged", or = false),
    flaggedReason = text("flagged_reason"),
    author = row("author")?.authorOrNull(),
    repostedBy = row("reposted_by")?.authorOrNull(),
    counts =
        row("counts").let {
            Post.Counts(
                likes = it?.int("likes") ?: 0,
                reposts = it?.int("reposts") ?: 0,
                replies = it?.int("replies") ?: 0,
                bookmarks = it?.int("bookmarks") ?: 0,
            )
        },
    viewer =
        row("viewer").let {
            Post.Viewer(
                liked = it?.flag("liked") ?: false,
                bookmarked = it?.flag("bookmarked") ?: false,
                reposted = it?.flag("reposted") ?: false,
            )
        },
    question = row("question")?.postQuestion(),
    quote = row("quote")?.postQuote(),
    replyTo = row("reply_to")?.let { to -> to.id("id")?.let { Post.ReplyTo(it, to.text("username"), to.string("body")) } },
    guestId = row("sender_hint")?.takeIf { it.text("state") == "revealed" }?.id("id"),
    category = Category.of(text("category")),
    createdAt = date("created_at") ?: Instant.DISTANT_PAST,
    lastActivityAt = date("last_activity_at"),
)

private fun JsonRow.postQuestion(): Post.Question? = Post.Question(
    id = id("id") ?: return null,
    body = string("body"),
    // Never name a sender the server did not clearly name.
    isAnonymous = flag("is_anonymous", or = true),
    author = row("author")?.authorOrNull(),
    media = postMedia(),
    createdAt = date("created_at") ?: Instant.DISTANT_PAST,
)

private fun JsonRow.postQuote(): Post.Quote? = Post.Quote(
    id = id("id") ?: return null,
    postId = id("post_id"),
    body = string("body"),
    isAnonymous = flag("is_anonymous", or = false),
    author = row("author")?.authorOrNull(),
)

/** Somebody without an id costs the name and not the post. */
private fun JsonRow.authorOrNull() = if (id("id") == null) null else author()

/**
 * What a message carries besides its text: `media` for things the server looked up, else the
 * uploaded picture in `media_url`. Chats and questions use it too.
 */
fun JsonRow.postMedia(): PostMedia? {
    row("media")?.let { return it.attachment() }
    val type = text("media_type")?.lowercase()
    val url = string("media_url")
    if (type == null && url.isNullOrEmpty()) return null
    val address = url.orEmpty()
    return when {
        type == "draw" || type == "drawing" -> PostMedia.Drawing(address)
        type?.startsWith("video") == true -> PostMedia.Video(address)
        type == null || type.startsWith("image") || type == "gif" -> PostMedia.Image(address, isAnimated = isGif(type, address))
        else -> PostMedia.Unknown(type)
    }
}

private fun isGif(
    type: String?,
    url: String,
) = type == "gif" || type == "image/gif" || url.substringBefore('?').endsWith(".gif", ignoreCase = true)

private fun JsonRow.attachment(): PostMedia {
    val type = string("type").orEmpty()
    val id = id("id")?.takeIf { it.isNotEmpty() } ?: return PostMedia.Unknown(type)
    val meta = row("meta")
    return when (type) {
        "game" -> gameCard()?.let { PostMedia.Game(it) } ?: PostMedia.Unknown(type)

        "movie" ->
            PostMedia.Movie(
                id = id,
                title = string("title").orEmpty(),
                isSeries = meta?.text("kind") == "tv",
                poster = text("image"),
                backdrop = text("backdrop"),
                logo = meta?.text("logo"),
                overview = meta?.text("overview"),
                rating = meta?.double("rate"),
                raters = meta?.whole("raters"),
                runtimeMinutes = meta?.whole("runtime"),
                year = meta?.whole("year"),
            )

        "song" ->
            PostMedia.Song(
                id = id,
                title = string("title").orEmpty(),
                artist = meta?.text("artist") ?: text("subtitle"),
                album = meta?.text("album"),
                artwork = text("image"),
                // The only keys of the API in camel case.
                previewUrl = meta?.text("previewUrl"),
                url = meta?.text("url"),
                durationMs = meta?.long("duration"),
            )

        else -> PostMedia.Unknown(type)
    }
}

/** Old posts hold "7.5" where new ones hold a whole number. */
private fun JsonRow.whole(key: String): Int? = int(key) ?: double(key)?.let { truncate(it).toInt() }

fun JsonRow.liker(): Liker = Liker(author(), date("liked_at"))

fun JsonRow.reposter(): Reposter = Reposter(
    user = author(),
    repostedAt = date("reposted_at"),
    quote = row("quote")?.let { quote -> quote.id("id")?.let { Reposter.Quote(it, quote.string("body")) } },
)

fun JsonRow.linkPreview(): LinkPreview = LinkPreview(
    id = id("id") ?: missing("id"),
    title = string("title").orEmpty().unescaped(),
    summary = text("summary")?.unescaped(),
    image = text("image"),
    author = row("author")?.authorOrNull(),
    createdAt = date("created_at"),
)

fun JsonRow.postShareLink(): PostShareLink = PostShareLink(
    publicId = id("public_id") ?: missing("public_id"),
    url = text("url") ?: missing("url"),
    imageUrl = text("image_url"),
)

/** The server escapes these texts for a web page. `&amp;` goes last, or an escaped "&lt;" would change twice. */
private fun String.unescaped(): String = replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#039;", "'")
    .replace("&amp;", "&")
