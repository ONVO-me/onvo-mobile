package me.onvo.presentation.feature.stories

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryFeed
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.feature.stories.StoryViewersPage
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.StoryComment
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.repository.StoryPerson
import me.onvo.domain.repository.UserRepository

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class StoriesViewModelTest {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadPopulatesGroupsAndEnrichesSelfStory() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val selfStory = sampleStory(id = "s-self", authorId = "", authorUsername = "", authorFullname = "")
        val otherStory = sampleStory(id = "s-2", authorId = "u2", authorUsername = "alex", authorFullname = "Alex")
        val repo = FakeStoriesRepository(
            pages = listOf(
                StoryFeed(
                    ownStories = persistentListOf(selfStory),
                    followedStories = persistentListOf(
                        StoryGroup("u2", "alex", "Alex", null, persistentListOf(otherStory), hasUnviewed = true),
                    ),
                    hasMore = false,
                ),
            ),
        )
        val userRepo = FakeStoriesUserRepository(sampleCurrentUser(id = "u1", username = "me", fullName = "Me User"))
        val vm = StoriesViewModel(repo, FakeStoryDiscussion(), userRepo, TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()

        val state = vm.state.value
        assertTrue(state.loaded)
        assertEquals(0, state.ownGroupIndex)
        assertEquals(2, state.groups.size)
        assertEquals("u1", state.groups[0].authorId)
        assertEquals("me", state.groups[0].authorUsername)
        assertEquals("u2", state.groups[1].authorId)
    }

    @Test
    fun editCaptionUpdatesLocalModelOnSuccess() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val story = sampleStory(id = "s1", authorId = "u1", authorUsername = "me", caption = "old")
        val repo = FakeStoriesRepository(pages = listOf(StoryFeed(ownStories = persistentListOf(story))))
        val discussion = FakeStoryDiscussion()
        val vm = StoriesViewModel(repo, discussion, FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        val result = vm.editCaption("s1", "  updated caption  ")

        assertTrue(result is AppResult.Success)
        assertEquals("updated caption", vm.state.value.stories.first().caption)
        assertEquals("updated caption", discussion.lastEditedCaption)
    }

    @Test
    fun editCaptionPreservesLocalModelOnFailure() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val story = sampleStory(id = "s1", authorId = "u1", authorUsername = "me", caption = "keep")
        val repo = FakeStoriesRepository(pages = listOf(StoryFeed(ownStories = persistentListOf(story))))
        val discussion = FakeStoryDiscussion(failEditCaption = true)
        val vm = StoriesViewModel(repo, discussion, FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        val result = vm.editCaption("s1", "new")

        assertTrue(result is AppResult.Failure)
        assertEquals("keep", vm.state.value.stories.first().caption)
    }

    @Test
    fun toggleLikeRollsBackOnFailure() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val story = sampleStory(id = "s1", authorId = "u2", authorUsername = "alex", likeCount = 3, liked = false)
        val repo = FakeStoriesRepository(
            pages = listOf(
                StoryFeed(
                    followedStories = persistentListOf(
                        StoryGroup("u2", "alex", "Alex", null, persistentListOf(story), hasUnviewed = true),
                    ),
                ),
            ),
            failLike = true,
        )
        val vm = StoriesViewModel(repo, FakeStoryDiscussion(), FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        val result = vm.toggleLike("s1")

        assertTrue(result is AppResult.Failure)
        val after = vm.state.value.stories.first()
        assertFalse(after.viewerHasLiked)
        assertEquals(3, after.likeCount)
    }

    @Test
    fun markSeenDimsRingAndCallsRepository() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val story = sampleStory(id = "s1", authorId = "u2", authorUsername = "alex", viewed = false)
        val repo = FakeStoriesRepository(
            pages = listOf(
                StoryFeed(
                    followedStories = persistentListOf(
                        StoryGroup("u2", "alex", "Alex", null, persistentListOf(story), hasUnviewed = true),
                    ),
                ),
            ),
        )
        val vm = StoriesViewModel(repo, FakeStoryDiscussion(), FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        assertTrue(vm.state.value.groups.first().hasUnviewed)

        vm.markSeen("s1")

        assertFalse(vm.state.value.groups.first().hasUnviewed)
        assertEquals(listOf("s1"), repo.markedViewedIds)
    }

    @Test
    fun deleteStoryRemovesLocallyOnSuccess() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val story = sampleStory(id = "s1", authorId = "u1", authorUsername = "me")
        val repo = FakeStoriesRepository(pages = listOf(StoryFeed(ownStories = persistentListOf(story))))
        val vm = StoriesViewModel(repo, FakeStoryDiscussion(), FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        assertEquals(1, vm.state.value.stories.size)

        val result = vm.deleteStory("s1")

        assertTrue(result is AppResult.Success)
        assertTrue(vm.state.value.stories.isEmpty())
        assertNull(vm.state.value.ownGroupIndex)
    }

    @Test
    fun loadMoreDeduplicatesAndStopsWhenExhausted() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val s1 = sampleStory(id = "s1", authorId = "u2", authorUsername = "a")
        val s2 = sampleStory(id = "s2", authorId = "u3", authorUsername = "b")
        val repo = FakeStoriesRepository(
            pages = listOf(
                StoryFeed(
                    followedStories = persistentListOf(StoryGroup("u2", "a", "A", null, persistentListOf(s1), true)),
                    hasMore = true,
                    nextCursor = PageCursor.Offset(1),
                ),
                StoryFeed(
                    followedStories = persistentListOf(
                        StoryGroup("u2", "a", "A", null, persistentListOf(s1), true),
                        StoryGroup("u3", "b", "B", null, persistentListOf(s2), true),
                    ),
                    hasMore = false,
                    nextCursor = null,
                ),
            ),
        )
        val vm = StoriesViewModel(repo, FakeStoryDiscussion(), FakeStoriesUserRepository(), TestStoriesDispatchers(dispatcher))

        vm.loadIfNeeded()
        assertEquals(1, vm.state.value.stories.size)
        assertTrue(vm.state.value.hasMore)

        vm.loadMore()
        assertEquals(listOf("s1", "s2"), vm.state.value.stories.map { it.id })
        assertFalse(vm.state.value.hasMore)
    }
}

internal class TestStoriesDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val unconfined: CoroutineDispatcher = dispatcher
}

@OptIn(ExperimentalTime::class)
internal fun sampleStory(
    id: String,
    authorId: String,
    authorUsername: String,
    authorFullname: String = authorUsername,
    caption: String? = null,
    likeCount: Int = 0,
    liked: Boolean = false,
    viewed: Boolean = false,
): Story = Story(
    id = id,
    authorId = authorId,
    authorUsername = authorUsername,
    authorFullname = authorFullname,
    authorAvatarUrl = null,
    createdAt = Instant.fromEpochSeconds(1_700_000_000),
    expiresAt = Instant.fromEpochSeconds(1_700_086_400),
    mediaUrl = "https://cdn.onvo.me/story/$id.jpg",
    caption = caption,
    likeCount = likeCount,
    viewCount = 0,
    viewerHasLiked = liked,
    viewerHasViewed = viewed,
)

internal fun sampleCurrentUser(id: String, username: String, fullName: String): CurrentUser = CurrentUser(
    user = User.EMPTY.copy(id = id, username = username, fullName = fullName),
    email = "$username@onvo.me",
    phone = null,
    permissions = UserPermissions(
        canPostStory = true,
        canSendAnonymousReply = true,
        canExtendMedia = false,
        isPlusSubscriber = false,
    ),
    settings = UserSettings(
        onlyRegisteredCanMessage = false,
        onlyVerifiedCanMessage = false,
        filterProfanity = true,
        countryFilter = null,
        hideStoryViews = false,
        notifyOnNewQuestion = true,
        notifyOnFollower = true,
        notifyOnReply = true,
        notifyOnRecommendation = true,
        notifyOnStoryLike = true,
        notifyOnStoryView = true,
    ),
)

internal class FakeStoriesRepository(
    private val pages: List<StoryFeed> = emptyList(),
    private val storyById: Map<String, AppResult<Story?, AppError>> = emptyMap(),
    private val failLike: Boolean = false,
) : StoriesRepository {
    private var pageIndex = 0
    val markedViewedIds = mutableListOf<String>()

    override suspend fun fetchStory(id: String): AppResult<Story?, AppError> =
        storyById[id] ?: AppResult.success(null)

    override suspend fun fetchStoriesFeed(cursor: PageCursor): AppResult<StoryFeed, AppError> {
        val index = if (cursor == PageCursor.FirstPage) 0 else pageIndex
        val page = pages.getOrElse(index) { StoryFeed(hasMore = false) }
        pageIndex = index + 1
        return AppResult.success(page)
    }

    override suspend fun fetchStoryViews(storyId: String, cursor: PageCursor): AppResult<StoryViewersPage, AppError> =
        AppResult.success(StoryViewersPage(persistentListOf(), 0, null, false))

    override suspend fun markViewed(storyId: String): EmptyResult<AppError> {
        markedViewedIds += storyId
        return AppResult.success(Unit)
    }

    override suspend fun like(storyId: String): EmptyResult<AppError> =
        if (failLike) AppResult.failure(AppError.Network.NoConnection()) else AppResult.success(Unit)

    override suspend fun unlike(storyId: String): EmptyResult<AppError> =
        if (failLike) AppResult.failure(AppError.Network.NoConnection()) else AppResult.success(Unit)

    override suspend fun delete(storyId: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun createStory(imageLocalPath: String, caption: String?): AppResult<Story, AppError> =
        AppResult.success(sampleStory(id = "created", authorId = "u1", authorUsername = "me", caption = caption))
}

internal class FakeStoryDiscussion(
    private val failEditCaption: Boolean = false,
) : StoryDiscussion {
    var lastEditedCaption: String? = null

    override suspend fun comments(storyId: String): AppResult<List<StoryComment>, AppError> =
        AppResult.success(emptyList())

    override suspend fun comment(
        storyId: String,
        body: String,
        parent: String?,
        anonymous: Boolean,
    ): AppResult<StoryComment, AppError> =
        AppResult.success(StoryComment("c1", null, body, 0, false, emptyList()))

    override suspend fun likeComment(id: String, like: Boolean): AppResult<Boolean, AppError> =
        AppResult.success(like)

    override suspend fun editCaption(storyId: String, caption: String): EmptyResult<AppError> {
        if (failEditCaption) return AppResult.failure(AppError.Network.NoConnection())
        lastEditedCaption = caption
        return AppResult.success(Unit)
    }

    override suspend fun likers(storyId: String): AppResult<List<StoryPerson>, AppError> =
        AppResult.success(emptyList())
}

internal class FakeStoriesUserRepository(initial: CurrentUser? = null) : UserRepository {
    override val currentUser: Flow<CurrentUser?> = MutableStateFlow(initial)
    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> = error("unused")
    override suspend fun fetchUser(id: String?, username: String?): AppResult<User, AppError> = error("unused")
    override suspend fun follow(userId: String): AppResult<FollowState, AppError> = error("unused")
    override suspend fun unfollow(userId: String): AppResult<FollowState, AppError> = error("unused")
    override suspend fun fetchFollowRequests(cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")
    override suspend fun manageFollower(userId: String, action: FollowerAction): EmptyResult<AppError> = error("unused")
    override suspend fun fetchFollowers(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")
    override suspend fun fetchFollowing(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")
    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ): EmptyResult<AppError> = error("unused")
    override suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError> = error("unused")
    override suspend fun updateUsername(username: String): EmptyResult<AppError> = error("unused")
    override suspend fun updateEmail(email: String): EmptyResult<AppError> = error("unused")
    override suspend fun updatePhone(phone: String): EmptyResult<AppError> = error("unused")
    override suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError> = error("unused")
    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = error("unused")
}
