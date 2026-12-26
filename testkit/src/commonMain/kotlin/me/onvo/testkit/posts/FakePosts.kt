package me.onvo.testkit.posts

import kotlin.time.Clock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.EngagementFailure
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Engagements
import me.onvo.domain.posts.Liker
import me.onvo.domain.posts.LinkPreview
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostShareLink
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.RepliesRepository
import me.onvo.domain.posts.ReplyDraft
import me.onvo.domain.posts.Reposter
import me.onvo.domain.posts.ThreadPage
import me.onvo.domain.posts.ViewSource

private val notFound = AppResult.failure(AppError.Network.ClientError(404))

/** Posts without a server. Replace the functions to answer something else, or to wait. */
class FakePosts(
    var known: List<Post> = emptyList(),
) : PostsRepository {
    var onHome: () -> PageSource<Post> = { PageSource.fixed(known) }
    var onFollowing: () -> PageSource<Post> = { PageSource.fixed(known) }
    var onLatest: () -> PageSource<Post> = { PageSource.fixed(known) }
    var onCategory: (Category) -> PageSource<Post> = { PageSource.fixed(known) }
    var onBookmarks: () -> PageSource<Post> = { PageSource.fixed(known) }
    var onThread: suspend (postId: String, cursor: String?, focus: String?) -> AppResult<ThreadPage, AppError> = { id, _, _ ->
        val page = known.filter { it.postId == id }
        if (page.isEmpty()) notFound else AppResult.success(ThreadPage(page.toImmutableList()))
    }
    var onEdit: suspend (String, String) -> EmptyResult<AppError> = { _, _ -> AppResult.success(Unit) }
    var onDelete: suspend (Post) -> EmptyResult<AppError> = { AppResult.success(Unit) }
    var onLikers: suspend (String) -> AppResult<List<Liker>, AppError> = { AppResult.success(emptyList()) }
    var onReposters: suspend (String) -> AppResult<List<Reposter>, AppError> = { AppResult.success(emptyList()) }

    /** Every change that was sent, such as `edit 2 Text` or `hide 3`. */
    val sent = mutableListOf<String>()

    override fun home(category: Category?) = onHome()

    override fun following() = onFollowing()

    override fun latest(category: Category?) = onLatest()

    override fun category(category: Category) = onCategory(category)

    override fun byUser(
        user: String,
        includeReplies: Boolean,
    ) = PageSource.fixed(known.filter { it.author?.id == user })

    override fun answers(user: String) = PageSource.fixed(known.filter { it.author?.id == user && it.question != null })

    override fun comments(user: String) = PageSource.fixed(known.filter { it.author?.id == user && it.isComment })

    override fun bookmarks(category: Category?) = onBookmarks()

    override fun peek(postId: String): Post? = known.firstOrNull { it.postId == postId && !it.isComment }

    override fun observe(postId: String): Flow<Post?> = MutableStateFlow(peek(postId))

    override suspend fun load(postId: String): AppResult<Post, AppError> = peek(postId)?.let { AppResult.success(it) } ?: notFound

    override suspend fun thread(
        postId: String,
        cursor: String?,
        focus: String?,
    ) = onThread(postId, cursor, focus)

    override suspend fun owner(postId: String): AppResult<Author, AppError> =
        peek(postId)?.author?.let { AppResult.success(it) } ?: notFound

    override suspend fun likers(messageId: String): AppResult<ImmutableList<Liker>, AppError> = onLikers(messageId).immutable()

    override suspend fun reposters(messageId: String): AppResult<ImmutableList<Reposter>, AppError> = onReposters(messageId).immutable()

    override suspend fun create(draft: PostDraft): AppResult<Post, AppError> = notFound

    override suspend fun quote(
        messageId: String,
        body: String,
        photo: PostAttachment.Photo?,
    ): AppResult<Post, AppError> = notFound

    override suspend fun edit(
        messageId: String,
        body: String,
    ): EmptyResult<AppError> {
        sent += "edit $messageId $body"
        return onEdit(messageId, body).also { if (it is AppResult.Success) announce(PostChange.Edited(messageId, body)) }
    }

    override suspend fun delete(post: Post): EmptyResult<AppError> {
        sent += "delete ${post.id}"
        return onDelete(post).also {
            val postId = post.postId ?: return@also
            if (it is AppResult.Success) {
                announce(
                    if (post.isComment) PostChange.RemovedReply(post.id, postId) else PostChange.Removed(postId),
                )
            }
        }
    }

    override suspend fun setHidden(
        postId: String,
        hidden: Boolean,
    ): EmptyResult<AppError> {
        sent += (if (hidden) "hide " else "show ") + postId
        announce(if (hidden) PostChange.Hidden(postId) else PostChange.Shown(postId))
        return AppResult.success(Unit)
    }

    override suspend fun linkPreview(messageId: String): AppResult<LinkPreview, AppError> = notFound

    override suspend fun shareLink(messageId: String): AppResult<PostShareLink, AppError> = notFound

    override suspend fun shareImage(publicId: String): AppResult<String?, AppError> = AppResult.success(null)

    override fun opened(
        postId: String,
        source: ViewSource?,
    ) {
        sent += "opened $postId"
    }

    override val changes = MutableSharedFlow<PostChange>(extraBufferCapacity = 64)

    override fun announce(change: PostChange) {
        changes.tryEmit(change)
    }

    private fun <T> AppResult<List<T>, AppError>.immutable(): AppResult<ImmutableList<T>, AppError> = when (this) {
        is AppResult.Success -> AppResult.success(value.toImmutableList())
        is AppResult.Failure -> this
    }
}

/** Likes that always succeed. */
class FakeEngagement : EngagementRepository {
    override val engagements = MutableStateFlow(Engagements())
    override val failures = MutableSharedFlow<EngagementFailure>(extraBufferCapacity = 8)

    /** What the ranking was told, such as `seen 1` or `read 1 2000`. */
    val reports = mutableListOf<String>()

    override fun toggle(
        kind: EngagementKind,
        post: Post,
    ) = set(kind, post, !engagements.value.isOn(kind, post))

    override fun set(
        kind: EngagementKind,
        post: Post,
        isOn: Boolean,
    ) = engagements.update { it.with(Engagements.Key(post.id, kind), isOn) }

    override fun impression(messageId: String) {
        reports += "seen $messageId"
    }

    override fun dwell(
        messageId: String,
        milliseconds: Long,
    ) {
        reports += "read $messageId $milliseconds"
    }

    override fun open(messageId: String) {
        reports += "open $messageId"
    }

    override fun flush() {
        reports += "flush"
    }
}

/** Replies that wait until a test lets them arrive or fail. */
class FakeReplies : RepliesRepository {
    val all = MutableStateFlow(persistentListOf<PendingReply>() as ImmutableList<PendingReply>)
    val drafts = mutableMapOf<String, ReplyDraft>()

    override fun pending(postId: String): Flow<ImmutableList<PendingReply>> =
        all.map { rows -> rows.filter { it.postId == postId }.toImmutableList() }

    override val ownGuestReplies = MutableStateFlow<ImmutableSet<String>>(persistentSetOf())

    override fun send(
        post: Post,
        body: String,
        author: Author,
        target: Post?,
    ) {
        val reply =
            PendingReply(
                id = "pending-${all.value.size + 1}",
                postId = post.postId.orEmpty(),
                parentId = target?.id ?: post.id,
                body = body,
                author = author,
                writtenAt = Clock.System.now(),
            )
        all.update { (it + reply).toImmutableList() }
    }

    override fun retry(id: String) = change(id, PendingReply.State.Waiting)

    fun fail(
        id: String,
        error: AppError = AppError.Network.NoConnection(),
    ) = change(id, PendingReply.State.Failed(error))

    private fun change(
        id: String,
        state: PendingReply.State,
    ) = all.update { rows -> rows.map { if (it.id == id) it.copy(state = state) else it }.toImmutableList() }

    override fun cancel(id: String): PendingReply? {
        val reply = all.value.firstOrNull { it.id == id }
        all.update { rows -> rows.filterNot { it.id == id }.toImmutableList() }
        return reply
    }

    override fun draft(postId: String): ReplyDraft = drafts[postId] ?: ReplyDraft()

    override fun keep(
        postId: String,
        draft: ReplyDraft,
    ) {
        drafts[postId] = draft
    }
}
