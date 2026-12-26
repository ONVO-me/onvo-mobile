package me.onvo.data.posts

import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.flatMap
import me.onvo.core.result.getOrElse
import me.onvo.core.result.getOrNull
import me.onvo.core.result.map
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.people.author
import me.onvo.data.session.forThisAccount
import me.onvo.data.session.untilAccountChanges
import me.onvo.data.session.withNumber
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.Liker
import me.onvo.domain.posts.LinkPreview
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.posts.PostShareLink
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.Reposter
import me.onvo.domain.posts.ThreadPage
import me.onvo.domain.posts.ViewSource
import me.onvo.domain.session.SessionScopedCache

/** @param me who is signed in, for a new post that can not be read back at once. */
class PostsRepositoryImpl(
    private val api: Api,
    private val appScope: AppCoroutineScope,
    private val engagement: EngagementRepositoryImpl,
    private val news: PostNews,
    private val me: () -> Author? = { null },
) : PostsRepository,
    SessionScopedCache {
    private val shelf = PostShelf()

    override val changes: SharedFlow<PostChange> = news.changes

    init {
        // Undispatched, so that nothing told right after the start is missed.
        appScope.scope.launch(start = CoroutineStart.UNDISPATCHED) { news.changes.collect(shelf::apply) }
    }

    // Lists

    override fun home(category: Category?): PageSource<Post> {
        fun request(
            cursor: String?,
            refresh: Boolean,
        ) = ApiRequest.get(
            "feed/home",
            "cursor" to cursor,
            "category" to category?.slug,
            "limit" to PAGE,
            // Puts new posts and new replies first. Only the first page takes it.
            "refresh" to true.takeIf { refresh && cursor == null },
            cached = cursor == null && !refresh,
        )
        return HomeFeedSource(saved = api.page({ request(null, false) }) { it.post() }::cached) { cursor, refresh ->
            api.page({ request(it, refresh) }) { it.post() }.load(cursor)
        }.followed()
    }

    override fun following(): PageSource<Post> = list("feed/following")

    override fun latest(category: Category?): PageSource<Post> = list("posts", "category" to category?.slug)

    override fun category(category: Category): PageSource<Post> = list("posts/category/${category.slug}")

    override fun byUser(
        user: String,
        includeReplies: Boolean,
    ): PageSource<Post> = list("users/$user/posts", "include_replies" to 1.takeIf { includeReplies })

    override fun answers(user: String): PageSource<Post> = list("users/$user/replies")

    override fun comments(user: String): PageSource<Post> = byUser(user, includeReplies = true).only { it.isComment }

    override fun bookmarks(category: Category?): PageSource<Post> = list("posts/bookmarks", "category" to category?.slug)

    private fun list(
        path: String,
        vararg query: Pair<String, Any?>,
    ): PageSource<Post> = api
        .page({ cursor -> ApiRequest.get(path, *query, "limit" to PAGE, "cursor" to cursor, cached = cursor == null) }) { it.post() }
        .patient()
        .followed()

    /** Keeps the posts for [peek] and tells the engagement what the server says now. */
    private fun PageSource<Post>.followed(): PageSource<Post> {
        val source = this
        return PageSource.of(
            cached = { source.cached()?.also { shelf.remember(it.items) } },
            load = { cursor ->
                val askedAt = engagement.now()
                forThisAccount { source.load(cursor) }.onSuccess { learn(it.items, askedAt.takeIf { _ -> it.savedBecause == null }) }
            },
        )
    }

    private fun learn(
        posts: List<Post>,
        askedAt: ComparableTimeMark?,
    ) {
        if (askedAt != null) engagement.adopt(posts, askedAt)
        shelf.remember(posts)
    }

    // One post

    override fun peek(postId: String): Post? = shelf.posts.value[postId]?.let(engagement.engagements.value::applyTo)

    override fun observe(postId: String): Flow<Post?> =
        combine(shelf.posts, engagement.engagements) { posts, mine -> posts[postId]?.let(mine::applyTo) }.distinctUntilChanged()

    override suspend fun load(postId: String): AppResult<Post, AppError> = thread(postId).flatMap { page ->
        val post = page.messages.firstOrNull { !it.isComment && it.postId == postId }
        if (post == null) AppResult.failure(AppError.Local.NotFound(postId)) else AppResult.success(post)
    }

    override suspend fun thread(
        postId: String,
        cursor: String?,
        focus: String?,
    ): AppResult<ThreadPage, AppError> {
        val askedAt = engagement.now()
        return forThisAccount { api.thread(postId, cursor, focus) }
            .onSuccess { learn(it.messages, askedAt) }
            .onFailure { if (cursor == null && focus == null && it.isNotFound) news.tell(PostChange.Removed(postId)) }
    }

    override suspend fun owner(postId: String): AppResult<Author, AppError> = api.get("posts/$postId/owner") { it.author() }

    override suspend fun likers(messageId: String): AppResult<ImmutableList<Liker>, AppError> =
        api.list("posts/$messageId/likers") { it.liker() }.map { it.toImmutableList() }

    override suspend fun reposters(messageId: String): AppResult<ImmutableList<Reposter>, AppError> =
        api.list("posts/$messageId/reposters") { it.reposter() }.map { it.toImmutableList() }

    // Writing

    override suspend fun create(draft: PostDraft): AppResult<Post, AppError> {
        val ids =
            forThisAccount {
                api.post("posts", draft.json()) { answer ->
                    (answer.id("post_id") ?: answer.missing("post_id")) to (answer.id("message_id") ?: answer.missing("message_id"))
                }
            }.getOrElse { return AppResult.failure(it) }
        val own =
            Post(
                id = ids.second,
                postId = ids.first,
                body = draft.body?.trim(),
                media = draft.attachment.preview(),
                audience = draft.audience,
                category = draft.category,
                author = me(),
                createdAt = Clock.System.now(),
            )
        return AppResult.success(arrived(own))
    }

    override suspend fun quote(
        messageId: String,
        body: String,
        photo: PostAttachment.Photo?,
    ): AppResult<Post, AppError> = withNumber(messageId) { id ->
        // Without a text the server would repost and drop the photo without a word.
        val text = body.trim().ifEmpty { return AppResult.failure(AppError.Validation.Required("body")) }
        val ids =
            forThisAccount {
                api.post("messages/repost", jsonBody("message_id" to id, "body" to text, *photo.fields())) { answer ->
                    (answer.id("post_id") ?: answer.missing("post_id")) to (answer.id("id") ?: answer.missing("id"))
                }
            }.getOrElse { return AppResult.failure(it) }
        val own =
            Post(
                id = ids.second,
                postId = ids.first,
                quoteId = messageId,
                body = text,
                media = photo.preview(),
                author = me(),
                createdAt = Clock.System.now(),
            )
        AppResult.success(arrived(own))
    }

    /**
     * It is published. The server knows best what it looks like, but an answer that gets lost here
     * must not look like a failure, or it would be published twice.
     */
    private suspend fun arrived(own: Post): Post {
        val post = load(own.postId ?: own.id).getOrNull() ?: own.also { shelf.remember(listOf(it)) }
        news.tell(PostChange.Arrived(post))
        return post
    }

    private fun PostAttachment?.preview(): PostMedia? =
        (this as? PostAttachment.Photo)?.let { if (it.isDrawing) PostMedia.Drawing(it.file.url) else PostMedia.Image(it.file.url) }

    override suspend fun edit(
        messageId: String,
        body: String,
    ): EmptyResult<AppError> {
        val text = body.trim()
        return api.patch("messages/$messageId", jsonBody("body" to text)).onSuccess { news.tell(PostChange.Edited(messageId, text)) }
    }

    override suspend fun delete(post: Post): EmptyResult<AppError> = withNumber(post.id) { id ->
        val thread = post.postId ?: post.id
        val answer = api.delete("messages", jsonBody("ids" to listOf(id))) { it.int("affected") ?: 1 }
        // Somebody else, or another device, was faster.
        val isGone = (answer as? AppResult.Failure)?.error?.isNotFound == true
        if (answer is AppResult.Failure && !isGone) return answer
        if (answer is AppResult.Success && answer.value == 0) {
            // The server says yes and deleted nothing, so what is on screen is not the truth.
            news.tell(PostChange.ThreadChanged(thread))
            return AppResult.failure(AppError.Network.Conflict())
        }
        val root = shelf.posts.value[thread]?.id
        news.tell(post.isGone())
        if (post.isComment && (post.parentId == null || post.parentId == root)) news.tell(PostChange.Replied(thread, -1))
        AppResult.success(Unit)
    }

    override suspend fun setHidden(
        postId: String,
        hidden: Boolean,
    ): EmptyResult<AppError> = api
        .put("feed/hidden/$postId", jsonBody("hidden" to hidden))
        .onSuccess { news.tell(if (hidden) PostChange.Hidden(postId) else PostChange.Shown(postId)) }

    // Sharing

    override suspend fun linkPreview(messageId: String): AppResult<LinkPreview, AppError> =
        api.get("og", "message_id" to messageId) { it.linkPreview() }

    override suspend fun shareLink(messageId: String): AppResult<PostShareLink, AppError> =
        withNumber(messageId) { id -> api.post("shares", jsonBody("message_id" to id)) { it.postShareLink() } }

    override suspend fun shareImage(publicId: String): AppResult<String?, AppError> {
        class Picture(
            val url: String?,
        )
        return api.get("shares/$publicId") { Picture(it.text("image_url")) }.map { it.url }
    }

    override fun opened(
        postId: String,
        source: ViewSource?,
    ) {
        appScope.scope.launch { untilAccountChanges { api.post("posts/$postId/view", jsonBody("source" to source?.wire)) } }
    }

    override fun announce(change: PostChange) = news.tell(change)

    override fun clearSession() = shelf.clear()

    private companion object {
        const val PAGE = 20
    }
}

/** Following pages wait for a busy server, see [patient]. */
private fun <T> PageSource<T>.patient(): PageSource<T> {
    val source = this
    return PageSource.of(
        cached = { source.cached() },
        load = { cursor -> if (cursor == null) source.load(null) else patient { source.load(cursor) } },
    )
}

/** Some of the rows. A page without any of them is skipped, or the list would seem to end there. */
private fun <T> PageSource<T>.only(wanted: (T) -> Boolean): PageSource<T> {
    val source = this

    fun Page<T>.some() = copy(items = items.filter(wanted))
    return PageSource.of(cached = { source.cached()?.some() }) { start ->
        var cursor = start
        var answer = source.load(cursor).map { it.some() }
        repeat(5) {
            val page = answer.getOrNull() ?: return@of answer
            cursor = page.next
            if (page.items.isNotEmpty() || cursor == null) return@of answer
            answer = source.load(cursor).map { it.some() }
        }
        answer
    }
}
