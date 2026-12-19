package me.onvo.presentation.feature.profile

import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.time.Instant
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.UserRepository

internal class CollectionDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main = dispatcher
    override val io = dispatcher
    override val default = dispatcher
    override val unconfined = dispatcher
}

/** Deliberately ignores cancellation, like a callback transport that finishes late. */
internal class DeferredCollectionReply<T> {
    private var continuation: Continuation<AppResult<PagedResult<T>, AppError>>? = null
    suspend fun await(): AppResult<PagedResult<T>, AppError> = suspendCoroutine { continuation = it }
    fun success(vararg items: T, next: PageCursor? = null, hasMore: Boolean = next != null) =
        finish(AppResult.success(PagedResult(items.toList().toPersistentList(), next, hasMore)))
    fun failure() = finish(AppResult.failure(AppError.Network.NoConnection()))
    private fun finish(result: AppResult<PagedResult<T>, AppError>) {
        val waiting = checkNotNull(continuation) { "The request must start before completing it" }
        continuation = null
        waiting.resume(result)
    }
}

internal data class PeopleRequest(
    val userId: String,
    val following: Boolean,
    val cursor: PageCursor,
    val reply: DeferredCollectionReply<User>,
)
internal class PeopleRepositoryFake(
    currentUserId: String? = null,
) : UserRepository {
    val requests = mutableListOf<PeopleRequest>()
    val managedFollowers = mutableListOf<Pair<String, FollowerAction>>()
    var manageFollowerResult: AppResult<Unit, AppError> = AppResult.Success(Unit)
    override val currentUser: Flow<CurrentUser?> = flowOf(currentUserId?.let { currentUser(it) })
    private suspend fun request(id: String, following: Boolean, cursor: PageCursor): AppResult<PagedResult<User>, AppError> {
        val response = DeferredCollectionReply<User>()
        requests += PeopleRequest(id, following, cursor, response)
        return response.await()
    }
    override suspend fun fetchFollowers(userId: String, cursor: PageCursor) = request(userId, false, cursor)
    override suspend fun fetchFollowing(userId: String, cursor: PageCursor) = request(userId, true, cursor)
    override suspend fun fetchCurrentUser() = error("Unexpected current-user request")
    override suspend fun fetchUser(id: String?, username: String?) = error("Unexpected profile request")
    override suspend fun fetchFollowRequests(cursor: PageCursor) = error("Unexpected follow requests")
    override suspend fun manageFollower(userId: String, action: FollowerAction): AppResult<Unit, AppError> {
        managedFollowers += userId to action
        return manageFollowerResult
    }

    override suspend fun follow(userId: String) = error("Unexpected mutation")
    override suspend fun unfollow(userId: String) = error("Unexpected mutation")
    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ) = error("Unexpected mutation")
    override suspend fun checkUsernameAvailable(username: String) = error("Unexpected mutation")
    override suspend fun updateUsername(username: String) = error("Unexpected mutation")
    override suspend fun updateEmail(email: String) = error("Unexpected mutation")
    override suspend fun updatePhone(phone: String) = error("Unexpected mutation")
    override suspend fun uploadProfilePhoto(localPath: String) = error("Unexpected mutation")
    override suspend fun requestAccountControlNotify() = error("Unexpected mutation")
}

internal data class CommentsRequest(val cursor: PageCursor, val reply: DeferredCollectionReply<Post>)
internal class CommentsRepositoryFake : FeedRepository {
    val requests = mutableListOf<CommentsRequest>()
    // There is intentionally no user selector: the repository/API uses the signed-in account.
    override suspend fun fetchOwnComments(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> {
        val response = DeferredCollectionReply<Post>()
        requests += CommentsRequest(cursor, response)
        return response.await()
    }
    override suspend fun fetchTimeline(cursor: PageCursor) = error("Own comments must not use the home feed")
    override suspend fun fetchUserPosts(userId: String, cursor: PageCursor) = error("Own comments must not select a profile")
    override suspend fun fetchUserReposts(userId: String, cursor: PageCursor) = error("Unexpected public feed")
    override suspend fun fetchUserLikes(userId: String, cursor: PageCursor) = error("Unexpected public feed")
    override suspend fun fetchCategoryFeed(category: PostCategory, cursor: PageCursor) = error("Unexpected category")
    override suspend fun fetchPost(id: String, threadId: String?) = error("No per-item fetch is needed")
    override suspend fun fetchThread(rootId: String, threadId: String?) = error("No per-item fetch is needed")
    override suspend fun createPost(content: PostContent, anonymous: Boolean) = error("Unexpected mutation")
    override suspend fun deletePost(id: String) = error("Unexpected mutation")
    override suspend fun undoDelete(id: String) = error("Unexpected mutation")
    override suspend fun like(id: String) = error("Unexpected mutation")
    override suspend fun unlike(id: String) = error("Unexpected mutation")
    override suspend fun repost(id: String) = error("Unexpected mutation")
    override suspend fun unrepost(id: String) = error("Unexpected mutation")
    override suspend fun bookmark(id: String) = error("Unexpected mutation")
    override suspend fun unbookmark(id: String) = error("Unexpected mutation")
    override suspend fun fetchBookmarks(cursor: PageCursor) = error("Unexpected bookmarks")
    override suspend fun fetchPostLikers(postId: String, cursor: PageCursor) = error("Unexpected likers")
    override suspend fun fetchReposters(messageId: String, cursor: PageCursor) = error("Unexpected reposters")
}

internal fun collectionUser(id: String) = User.EMPTY.copy(id = id, username = "user$id", fullName = "User $id")
internal fun collectionComment(id: String) = Post(
    id = id, authorId = "me", authorUsername = "me", authorFullname = "Me", authorAvatarUrl = null,
    authorIsVerified = false, createdAt = Instant.fromEpochMilliseconds(0), content = PostContent.Text("Comment $id"),
    replyToId = "root-message", originalPostId = null, engagement = PostEngagement(0, 0, 0, 0, 0),
    viewerActions = ViewerActions(false, false, false, false), threadId = "thread", isRoot = false,
)
