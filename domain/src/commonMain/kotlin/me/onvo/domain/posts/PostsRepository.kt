package me.onvo.domain.posts

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author

/**
 * Feeds, threads and own posts. For a list on a screen use [PostList], which keeps itself up to
 * date with [changes] and with the taps of [EngagementRepository].
 */
interface PostsRepository {
    // Lists

    /** "For you". Loading it from the start again ranks anew, with new posts first. */
    fun home(category: Category? = null): PageSource<Post>

    /** People the viewer follows, newest first. */
    fun following(): PageSource<Post>

    /** Every public post, newest first. Guests can read it. */
    fun latest(category: Category? = null): PageSource<Post>

    fun category(category: Category): PageSource<Post>

    /** Posts of a person, with their comments below others when [includeReplies] is set. */
    fun byUser(
        user: String,
        includeReplies: Boolean = false,
    ): PageSource<Post>

    /** Questions this person answered. */
    fun answers(user: String): PageSource<Post>

    /** Only the comments of a person, for "My comments". */
    fun comments(user: String): PageSource<Post>

    fun bookmarks(category: Category? = null): PageSource<Post>

    // One post

    /** What is known of the thread's post without asking the server. */
    fun peek(postId: String): Post?

    fun observe(postId: String): Flow<Post?>

    suspend fun load(postId: String): AppResult<Post, AppError>

    /**
     * One page of a post with its replies. [focus] opens around one message instead, with what it
     * answers, and has no following page.
     */
    suspend fun thread(
        postId: String,
        cursor: String? = null,
        focus: String? = null,
    ): AppResult<ThreadPage, AppError>

    /** The person a post belongs to, also when the viewer can not read the post. */
    suspend fun owner(postId: String): AppResult<Author, AppError>

    suspend fun likers(messageId: String): AppResult<ImmutableList<Liker>, AppError>

    suspend fun reposters(messageId: String): AppResult<ImmutableList<Reposter>, AppError>

    // Writing

    /** Publishes and announces [PostChange.Arrived]. */
    suspend fun create(draft: PostDraft): AppResult<Post, AppError>

    /**
     * Quotes a post. A photo needs a text beside it. The server takes no game and no film in a quote.
     */
    suspend fun quote(
        messageId: String,
        body: String,
        photo: PostAttachment.Photo? = null,
    ): AppResult<Post, AppError>

    /** Changes the text of a post, a reply or a quote. */
    suspend fun edit(
        messageId: String,
        body: String,
    ): EmptyResult<AppError>

    /** Deletes a post, or a reply below an own post. */
    suspend fun delete(post: Post): EmptyResult<AppError>

    /** "Not interested", and taking it back. */
    suspend fun setHidden(
        postId: String,
        hidden: Boolean,
    ): EmptyResult<AppError>

    // Sharing

    suspend fun linkPreview(messageId: String): AppResult<LinkPreview, AppError>

    /** Makes a link for a public post. Its picture follows a moment later, see [shareImage]. */
    suspend fun shareLink(messageId: String): AppResult<PostShareLink, AppError>

    /** Null while the server still draws the picture. */
    suspend fun shareImage(publicId: String): AppResult<String?, AppError>

    /** Counts a post that was opened. Pass a source when a link led here. */
    fun opened(
        postId: String,
        source: ViewSource? = null,
    )

    // News

    val changes: SharedFlow<PostChange>

    /** For screens that learn about a change elsewhere, such as an answered question. */
    fun announce(change: PostChange)
}

/** Likes, saves and reposts, and what the ranking learns from this person. */
interface EngagementRepository {
    val engagements: StateFlow<Engagements>

    /** A tap that was taken back. The open screen says so in a toast. */
    val failures: SharedFlow<EngagementFailure>

    /** Changes at once and sends one request at a time. The last tap wins. */
    fun toggle(
        kind: EngagementKind,
        post: Post,
    )

    fun set(
        kind: EngagementKind,
        post: Post,
        isOn: Boolean,
    )

    /** The card was truly visible, see [FeedVisits]. Counted once per message and session. */
    fun impression(messageId: String)

    /** The card left the screen, or the person did. Less than a second is not reading. */
    fun dwell(
        messageId: String,
        milliseconds: Long,
    )

    /** The thread is on screen and its post is loaded. */
    fun open(messageId: String)

    /** Sends what is waiting. Call it when the app leaves the foreground. */
    fun flush()
}

data class EngagementFailure(
    val kind: EngagementKind,
    val messageId: String,
    val error: AppError,
)
