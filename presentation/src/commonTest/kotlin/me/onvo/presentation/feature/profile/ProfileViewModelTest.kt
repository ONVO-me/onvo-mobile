package me.onvo.presentation.feature.profile

import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryFeed
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.feature.stories.StoryViewersPage
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.UserRepository

/**
 * Verifies iOS-parity ProfileViewModel invariants:
 * - Load states: Loading -> Loaded / NotFound (404) / Failed (non-404)
 * - loadIfNeeded deduplication & monotonic generation guard
 * - Story ring filtering (strictly authorId == profile.id, hidden when locked/muted, seen state)
 * - plusActive exposure from User.hasPlus
 * - Cursor paging with retryable postsFailed (both initial and page-2+ failures)
 * - Follow / private follow request / cancel request / unfollow via FollowState
 * - Block (= mute) optimistic toggle with full rollback on failure
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(
        feed: FakeFeedRepository = FakeFeedRepository(),
        user: FakeUserRepository = FakeUserRepository(currentUserId = "me"),
        blocking: FakeBlockingRepository = FakeBlockingRepository(),
        interactions: PostInteractionStore = PostInteractionStore(feed, TestDispatchers(testDispatcher)),
        stories: FakeStoriesRepository? = FakeStoriesRepository(),
    ) = ProfileViewModel(user, feed, interactions, TestDispatchers(testDispatcher), blocking, stories)

    @Test
    fun open_loads_user_posts_not_the_home_timeline() = runTest {
        val feed = FakeFeedRepository()
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("p1"), post("p2")), null, hasMore = false))
        val sut = vm(feed)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))

        assertEquals(ProfileContract.LoadState.Loaded, sut.state.value.loadState)
        assertEquals(listOf("42"), feed.userPostsCalls)
        assertEquals(0, feed.timelineCalls)
        assertEquals(listOf("p1", "p2"), sut.state.value.posts.map { it.id })
        assertEquals(ProfileContract.ThreadsState.Content, sut.state.value.threadsState)
        assertFalse(sut.state.value.isSelf)
    }

    @Test
    fun self_profile_resolves_to_current_user_id_and_exposes_plusActive() = runTest {
        val feed = FakeFeedRepository()
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("a")), null, hasMore = false))
        val user = FakeUserRepository(currentUserId = "me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "me", username = "me", hasPlus = true))
        }
        val sut = vm(feed, user)

        sut.onIntent(ProfileContract.Intent.Open(userId = null, username = null))

        assertEquals(listOf("me"), feed.userPostsCalls)
        assertTrue(sut.state.value.isSelf)
        assertTrue(sut.state.value.plusActive)
    }

    @Test
    fun http_404_transitions_to_notFound_without_retry_posts() = runTest {
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Failure(AppError.Network.ClientError(404, "Not found"))
        }
        val feed = FakeFeedRepository()
        val sut = vm(feed, user)

        sut.onIntent(ProfileContract.Intent.Open(userId = "missing", username = null))

        assertEquals(ProfileContract.LoadState.NotFound, sut.state.value.loadState)
        assertTrue(sut.state.value.posts.isEmpty())
        assertTrue(sut.state.value.stories.isEmpty())
        assertTrue(feed.userPostsCalls.isEmpty())
    }

    @Test
    fun non_404_initial_failure_transitions_to_failed_and_recovers_on_load() = runTest {
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Failure(AppError.Network.NoConnection())
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", username = "alice"))
        }
        val sut = vm(user = user)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))
        assertIs<ProfileContract.LoadState.Failed>(sut.state.value.loadState)

        sut.load(userId = "42", username = null)
        assertEquals(ProfileContract.LoadState.Loaded, sut.state.value.loadState)
        assertEquals("alice", sut.state.value.user.username)
    }

    @Test
    fun loadIfNeeded_skips_duplicate_load_for_same_key() = runTest {
        val user = FakeUserRepository("me")
        val sut = vm(user = user)

        sut.loadIfNeeded(userId = "42", username = null)
        sut.loadIfNeeded(userId = "42", username = null)

        assertEquals(1, user.fetchUserCalls.size)
    }

    @Test
    fun stories_ring_filters_strictly_by_profile_authorId_and_tracks_seen_state() = runTest {
        val storiesRepo = FakeStoriesRepository().apply {
            feedResult =
                AppResult.Success(
                    StoryFeed(
                        ownStories = persistentListOf(story(id = "own-1", authorId = "me", viewed = false)),
                        followedStories =
                            persistentListOf(
                                StoryGroup(
                                    authorId = "99",
                                    authorUsername = "other",
                                    authorAvatarUrl = null,
                                    stories = persistentListOf(story(id = "s-other", authorId = "99", viewed = false)),
                                    hasUnviewed = true,
                                ),
                                StoryGroup(
                                    authorId = "42",
                                    authorUsername = "target",
                                    authorAvatarUrl = null,
                                    stories =
                                        persistentListOf(
                                            story(id = "s-42-a", authorId = "42", viewed = true),
                                            story(id = "s-42-b", authorId = "42", viewed = false),
                                        ),
                                    hasUnviewed = true,
                                ),
                            ),
                    ),
                )
        }
        val sut = vm(stories = storiesRepo)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))

        assertEquals(listOf("s-42-a", "s-42-b"), sut.state.value.stories.map { it.id })
        assertTrue(sut.state.value.hasActiveStory)
        assertFalse(sut.state.value.allStoriesSeen)
    }

    @Test
    fun stories_ring_marks_allStoriesSeen_when_every_story_viewed() = runTest {
        val storiesRepo = FakeStoriesRepository().apply {
            feedResult =
                AppResult.Success(
                    StoryFeed(
                        followedStories =
                            persistentListOf(
                                StoryGroup(
                                    authorId = "42",
                                    authorUsername = "target",
                                    authorAvatarUrl = null,
                                    stories = persistentListOf(story(id = "s-1", authorId = "42", viewed = true)),
                                    hasUnviewed = false,
                                ),
                            ),
                    ),
                )
        }
        val sut = vm(stories = storiesRepo)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))

        assertTrue(sut.state.value.hasActiveStory)
        assertTrue(sut.state.value.allStoriesSeen)
    }

    @Test
    fun locked_private_profile_hides_stories_and_clears_threads() = runTest {
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", isPrivate = true, isFollowing = false))
        }
        val storiesRepo = FakeStoriesRepository().apply {
            feedResult =
                AppResult.Success(
                    StoryFeed(
                        followedStories =
                            persistentListOf(
                                StoryGroup(
                                    authorId = "42",
                                    authorUsername = "priv",
                                    authorAvatarUrl = null,
                                    stories = persistentListOf(story(id = "s-42", authorId = "42", viewed = false)),
                                    hasUnviewed = true,
                                ),
                            ),
                    ),
                )
        }
        val feed = FakeFeedRepository()
        val sut = vm(feed, user, stories = storiesRepo)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))

        assertTrue(sut.state.value.isLocked)
        assertFalse(sut.state.value.hasActiveStory)
        assertTrue(sut.state.value.stories.isEmpty())
        assertTrue(sut.state.value.posts.isEmpty())
        assertTrue(feed.userPostsCalls.isEmpty())
        assertEquals(0, storiesRepo.feedCalls)
    }

    @Test
    fun root_profile_tab_with_username_and_null_currentUser_resolves_isSelf() = runTest {
        val user = FakeUserRepository("me").apply {
            currentUserState.value = null
            userResults += AppResult.Success(User.EMPTY.copy(id = "1", username = "maya", fullName = "Maya Adeyemi"))
        }
        val sut = vm(user = user)

        sut.updateSelfIdentity(currentUserId = "1", currentUsername = "maya", isRootTab = true)
        sut.onIntent(ProfileContract.Intent.Open(userId = null, username = "maya"))

        assertTrue(sut.state.value.isSelf)
        assertEquals("maya", sut.state.value.user.username)
    }

    @Test
    fun updateSelfIdentity_recomputes_isSelf_when_status_arrives_after_load() = runTest {
        val user = FakeUserRepository("me").apply {
            currentUserState.value = null
            userResults += AppResult.Success(User.EMPTY.copy(id = "1", username = "maya", fullName = "Maya Adeyemi"))
        }
        val sut = vm(user = user)

        sut.onIntent(ProfileContract.Intent.Open(userId = null, username = "maya"))
        assertFalse(sut.state.value.isSelf)

        sut.updateSelfIdentity(currentUserId = "1", currentUsername = "maya", isRootTab = false)
        assertTrue(sut.state.value.isSelf)
    }

    @Test
    fun empty_threads_yields_empty_state() = runTest {
        val feed = FakeFeedRepository()
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(), null, hasMore = false))
        val sut = vm(feed)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))

        assertEquals(ProfileContract.ThreadsState.Empty, sut.state.value.threadsState)
        assertFalse(sut.state.value.postsLoading)
        assertFalse(sut.state.value.postsFailed)
    }

    @Test
    fun failed_threads_fetch_recovers_on_retry() = runTest {
        val feed = FakeFeedRepository()
        feed.userPostsPages += AppResult.Failure(AppError.Network.NoConnection())
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("x")), null, hasMore = false))
        val sut = vm(feed)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))
        assertTrue(sut.state.value.postsFailed)
        assertEquals(ProfileContract.ThreadsState.Error, sut.state.value.threadsState)

        sut.onIntent(ProfileContract.Intent.RetryThreads)
        assertFalse(sut.state.value.postsFailed)
        assertEquals(ProfileContract.ThreadsState.Content, sut.state.value.threadsState)
        assertEquals(listOf("x"), sut.state.value.posts.map { it.id })
    }

    @Test
    fun cursor_paging_preserves_page_one_and_retries_failed_page_two() = runTest {
        val next = PageCursor.Offset(20)
        val feed = FakeFeedRepository()
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("p1")), next, hasMore = true))
        feed.userPostsPages += AppResult.Failure(AppError.Network.NoConnection())
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("p2")), null, hasMore = false))
        val sut = vm(feed)

        sut.onIntent(ProfileContract.Intent.Open(userId = "42", username = null))
        assertEquals(listOf("p1"), sut.state.value.posts.map { it.id })
        assertTrue(sut.state.value.hasMore)

        sut.onIntent(ProfileContract.Intent.LoadMore)
        assertTrue(sut.state.value.postsFailed)
        assertEquals(listOf("p1"), sut.state.value.posts.map { it.id })

        sut.onIntent(ProfileContract.Intent.RetryThreads)
        assertFalse(sut.state.value.postsFailed)
        assertFalse(sut.state.value.hasMore)
        assertEquals(listOf("p1", "p2"), sut.state.value.posts.map { it.id })
        assertEquals(listOf(PageCursor.FirstPage, next, next), feed.userPostsCursors)
    }

    @Test
    fun toggleFollow_handles_private_request_and_cancel_request() = runTest {
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", isPrivate = true, isFollowing = false))
            userResults += AppResult.Failure(AppError.Network.NoConnection())
            userResults += AppResult.Failure(AppError.Network.NoConnection())
            followResult = AppResult.Success(FollowState(following = false, requested = true))
            unfollowResult = AppResult.Success(FollowState(following = false, requested = false))
        }
        val sut = vm(user = user)
        sut.onIntent(ProfileContract.Intent.Open("42", null))

        sut.onIntent(ProfileContract.Intent.FollowToggle)
        assertEquals(listOf("42"), user.followCalls)
        assertFalse(sut.state.value.user.isFollowing)
        assertTrue(sut.state.value.user.followRequested)
        assertTrue(sut.state.value.isLocked)

        // Tapping again while Requested cancels the pending request via unfollow.
        sut.onIntent(ProfileContract.Intent.FollowToggle)
        assertEquals(listOf("42"), user.unfollowCalls)
        assertFalse(sut.state.value.user.isFollowing)
        assertFalse(sut.state.value.user.followRequested)
    }

    @Test
    fun confirmed_follow_survives_failed_profile_read_and_refreshes_current_account_counts() = runTest {
        val feed = FakeFeedRepository()
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", followersCount = "10"))
            userResults += AppResult.Failure(AppError.Network.NoConnection())
        }
        val interactions = PostInteractionStore(feed, TestDispatchers(testDispatcher))
        val sut = vm(feed, user, interactions = interactions)
        sut.onIntent(ProfileContract.Intent.Open("42", null))

        sut.onIntent(ProfileContract.Intent.FollowToggle)

        assertEquals(listOf("42"), user.followCalls)
        assertTrue(sut.state.value.user.isFollowing)
        assertEquals("11", sut.state.value.user.followersCount)
        assertEquals(1, user.currentUserFetches)
        assertEquals(1L, interactions.relationshipRevision.value)
        assertFalse(sut.state.value.isActing)
        assertFalse(sut.state.value.updatingFollow)
    }

    @Test
    fun confirmed_follow_keeps_abbreviated_count_when_authoritative_refresh_fails() = runTest {
        val feed = FakeFeedRepository()
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", followersCount = "1.2K"))
            userResults += AppResult.Failure(AppError.Network.NoConnection())
        }
        val sut = vm(feed, user)
        sut.onIntent(ProfileContract.Intent.Open("42", null))

        sut.onIntent(ProfileContract.Intent.FollowToggle)

        assertTrue(sut.state.value.user.isFollowing)
        assertEquals("1.2K", sut.state.value.user.followersCount)
    }

    @Test
    fun mute_failure_rolls_back_optimistic_state_posts_and_stories_and_emits_error() = runTest {
        val feed = FakeFeedRepository().apply {
            userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("p1")), null, false))
        }
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", isFollowing = true, isMuted = false))
        }
        val storiesRepo = FakeStoriesRepository().apply {
            feedResult =
                AppResult.Success(
                    StoryFeed(
                        followedStories =
                            persistentListOf(
                                StoryGroup(
                                    authorId = "42",
                                    authorUsername = "u42",
                                    authorAvatarUrl = null,
                                    stories = persistentListOf(story(id = "s-42", authorId = "42", viewed = false)),
                                    hasUnviewed = true,
                                ),
                            ),
                    ),
                )
        }
        val blocking = FakeBlockingRepository().apply {
            blockResult = AppResult.Failure(AppError.Network.ClientError(500, "Mute failed"))
        }
        val sut = vm(feed, user, blocking, stories = storiesRepo)
        sut.onIntent(ProfileContract.Intent.Open("42", null))
        assertEquals(listOf("p1"), sut.state.value.posts.map { it.id })
        assertEquals(listOf("s-42"), sut.state.value.stories.map { it.id })

        var capturedEffect: ProfileContract.Effect? = null
        val job = launch { capturedEffect = sut.effect.first() }
        sut.onIntent(ProfileContract.Intent.ToggleMute)
        job.join()

        assertFalse(sut.state.value.user.isMuted)
        assertFalse(sut.state.value.user.isBlocked)
        assertTrue(sut.state.value.user.isFollowing)
        assertEquals(listOf("p1"), sut.state.value.posts.map { it.id })
        assertEquals(listOf("s-42"), sut.state.value.stories.map { it.id })
        assertFalse(sut.state.value.isActing)
        val errorEffect = assertIs<ProfileContract.Effect.ShowError>(capturedEffect)
        assertEquals("Mute failed", errorEffect.message)
    }

    @Test
    fun block_then_unblock_clears_relationships_without_refollow_and_emits_each_change() = runTest {
        val feed = FakeFeedRepository().apply {
            userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("original")), null, false))
            userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("original")), null, false))
        }
        val user = FakeUserRepository("me").apply {
            userResults += AppResult.Success(User.EMPTY.copy(id = "42", isFollowing = true, isFollowedBy = true))
            userResults += AppResult.Failure(AppError.Network.NoConnection())
            userResults += AppResult.Failure(AppError.Network.NoConnection())
        }
        val blocking = FakeBlockingRepository()
        val interactions = PostInteractionStore(feed, TestDispatchers(testDispatcher))
        val sut = vm(feed, user, blocking, interactions)
        sut.onIntent(ProfileContract.Intent.Open("42", null))
        assertEquals(1, sut.state.value.posts.size)

        sut.onIntent(ProfileContract.Intent.BlockClicked)

        assertTrue(sut.state.value.user.isBlocked)
        assertTrue(sut.state.value.user.isMuted)
        assertFalse(sut.state.value.user.isFollowing)
        assertFalse(sut.state.value.user.isFollowedBy)
        assertTrue(sut.state.value.posts.isEmpty())
        assertEquals(listOf("42"), blocking.blockCalls)
        assertEquals(1, feed.userPostsCalls.size)
        assertEquals(1L, interactions.relationshipRevision.value)

        sut.onIntent(ProfileContract.Intent.BlockClicked)

        assertFalse(sut.state.value.user.isBlocked)
        assertFalse(sut.state.value.user.isMuted)
        assertFalse(sut.state.value.user.isFollowing)
        assertFalse(sut.state.value.user.isFollowedBy)
        assertEquals(listOf("42"), blocking.unblockCalls)
        assertTrue(user.followCalls.isEmpty())
        assertTrue(user.unfollowCalls.isEmpty())
        assertEquals(listOf("original"), sut.state.value.posts.map { it.id })
        assertEquals(2L, interactions.relationshipRevision.value)
        assertEquals(2, user.currentUserFetches)
    }

    @Test
    fun own_profile_keeps_originals_and_answers_but_excludes_non_root_comments() = runTest {
        val answer = post("answer").copy(question = post("question").copy(isRoot = false))
        val privatePost = post("private-root").copy(authorId = "me", visibility = PostVisibility.Private)
        val feed = FakeFeedRepository().apply {
            userPostsPages +=
                AppResult.Success(
                    PagedResult(
                        persistentListOf(
                            post("original"),
                            answer,
                            privatePost,
                            post("orphan-comment").copy(isRoot = false, replyToId = null),
                            post("anonymous-comment").copy(isRoot = false, isAnonymous = true),
                        ),
                        null,
                        false,
                    ),
                )
        }
        val sut = vm(feed)

        sut.onIntent(ProfileContract.Intent.Open("me", null))

        assertTrue(sut.state.value.isSelf)
        assertEquals(listOf("original", "answer", "private-root"), sut.state.value.posts.map { it.id })
        assertEquals("question", sut.state.value.posts[1].question?.id)
        assertEquals(PostVisibility.Private, sut.state.value.posts[2].visibility)
    }

    @Test
    fun switching_profile_rejects_late_header_posts_and_stories_via_generation_guard() = runTest {
        val feed = FakeFeedRepository().apply {
            userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("old")), null, false))
        }
        val user = FakeUserRepository("me")
        val sut = vm(feed, user)
        sut.onIntent(ProfileContract.Intent.Open("42", null))

        val oldPage = DeferredCollectionReply<Post>()
        feed.userPostsHandler = { _, _ -> oldPage.await() }
        sut.onIntent(ProfileContract.Intent.Refresh)

        feed.userPostsHandler = null
        feed.userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("new-profile")), null, false))
        sut.onIntent(ProfileContract.Intent.Open("43", null))

        oldPage.success(post("stale"))
        assertEquals("43", sut.state.value.user.id)
        assertEquals(listOf("new-profile"), sut.state.value.posts.map { it.id })
        assertFalse(sut.state.value.isRefreshing)

        user.userResults += AppResult.Success(User.EMPTY.copy(id = "wrong-user"))
        sut.onIntent(ProfileContract.Intent.Refresh)
        assertEquals("43", sut.state.value.user.id)
        assertEquals(listOf("new-profile"), sut.state.value.posts.map { it.id })
        assertFalse(sut.state.value.isRefreshing)
    }

    @Test
    fun refresh_during_initial_load_coalesces_and_late_header_cannot_replace_new_profile() = runTest {
        val feed = FakeFeedRepository()
        val user = FakeUserRepository("me")
        val oldHeader = DeferredProfileReply<User>()
        user.fetchUserHandler = { _, _ -> oldHeader.await() }
        val sut = vm(feed, user)

        sut.onIntent(ProfileContract.Intent.Open("42", null))
        sut.onIntent(ProfileContract.Intent.Refresh)
        assertEquals(1, user.fetchUserCalls.size)

        user.fetchUserHandler = null
        sut.onIntent(ProfileContract.Intent.Open("43", null))
        oldHeader.success(User.EMPTY.copy(id = "42"))

        assertEquals("43", sut.state.value.user.id)
        assertEquals(listOf("43"), feed.userPostsCalls)
        assertFalse(sut.state.value.isRefreshing)
    }

    @Test
    fun remove_update_and_replyAdded_mutate_posts_in_place() = runTest {
        val feed = FakeFeedRepository().apply {
            userPostsPages += AppResult.Success(PagedResult(persistentListOf(post("p1"), post("p2")), null, false))
        }
        val sut = vm(feed)
        sut.onIntent(ProfileContract.Intent.Open("42", null))

        sut.onIntent(ProfileContract.Intent.ReplyAdded("p1"))
        assertEquals(1, sut.state.value.posts.first { it.id == "p1" }.engagement.replyCount)

        sut.onIntent(ProfileContract.Intent.UpdateThread(post("p1").copy(content = PostContent.Text("edited"))))
        assertEquals(PostContent.Text("edited"), sut.state.value.posts.first { it.id == "p1" }.content)

        sut.onIntent(ProfileContract.Intent.RemoveThread("p1"))
        assertEquals(listOf("p2"), sut.state.value.posts.map { it.id })
    }
}

// ---- Test doubles ---------------------------------------------------------

@OptIn(ExperimentalCoroutinesApi::class)
private class TestDispatchers(
    private val d: kotlinx.coroutines.CoroutineDispatcher,
) : DispatcherProvider {
    override val main = d
    override val io = d
    override val default = d
    override val unconfined = d
}

private fun post(id: String): Post =
    Post(
        id = id,
        authorId = "author-$id",
        authorUsername = "user$id",
        authorFullname = null,
        authorAvatarUrl = null,
        authorIsVerified = false,
        createdAt = Instant.fromEpochMilliseconds(0),
        content = PostContent.Text("post $id"),
        replyToId = null,
        originalPostId = null,
        engagement = PostEngagement(0, 0, 0, 0, 0),
        viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
    )

private fun story(
    id: String,
    authorId: String,
    viewed: Boolean,
): Story =
    Story(
        id = id,
        authorId = authorId,
        authorUsername = "user-$authorId",
        authorAvatarUrl = null,
        createdAt = Instant.fromEpochMilliseconds(0),
        expiresAt = Instant.fromEpochMilliseconds(86_400_000L),
        mediaUrl = "https://cdn.test/$id.jpg",
        caption = null,
        likeCount = 0,
        viewCount = 0,
        viewerHasLiked = false,
        viewerHasViewed = viewed,
    )

private class FakeStoriesRepository : StoriesRepository {
    var feedResult: AppResult<StoryFeed, AppError> = AppResult.Success(StoryFeed())
    var feedCalls = 0

    override suspend fun fetchStoriesFeed(cursor: PageCursor): AppResult<StoryFeed, AppError> {
        feedCalls++
        return feedResult
    }

    override suspend fun fetchStoryViews(
        storyId: String,
        cursor: PageCursor,
    ): AppResult<StoryViewersPage, AppError> = error("unused")

    override suspend fun markViewed(storyId: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun like(storyId: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unlike(storyId: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun delete(storyId: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun createStory(
        imageLocalPath: String,
        caption: String?,
    ): AppResult<Story, AppError> = error("unused")
}

private class FakeFeedRepository : FeedRepository {
    var userPostsHandler: (suspend (String, PageCursor) -> AppResult<PagedResult<Post>, AppError>)? = null
    val userPostsPages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
    val userPostsCalls = mutableListOf<String>()
    val userPostsCursors = mutableListOf<PageCursor>()
    var timelineCalls = 0

    override suspend fun fetchUserPosts(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError> {
        userPostsCalls += userId
        userPostsCursors += cursor
        userPostsHandler?.let { return it(userId, cursor) }
        return userPostsPages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty())
    }

    override suspend fun fetchTimeline(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> {
        timelineCalls++
        return AppResult.Success(PagedResult.empty())
    }

    override suspend fun like(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unlike(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun bookmark(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unbookmark(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun repost(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unrepost(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun fetchUserReposts(
        userId: String,
        cursor: PageCursor,
    ) = fetchUserPosts(userId, cursor)

    override suspend fun fetchUserLikes(
        userId: String,
        cursor: PageCursor,
    ) = fetchUserPosts(userId, cursor)

    override suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ) = error("unused")

    override suspend fun fetchPost(
        id: String,
        threadId: String?,
    ) = error("unused")

    override suspend fun fetchThread(
        rootId: String,
        threadId: String?,
    ): AppResult<PostThread, AppError> = error("unused")

    override suspend fun createPost(
        content: PostContent,
        anonymous: Boolean,
    ) = error("unused")

    override suspend fun deletePost(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun undoDelete(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun fetchBookmarks(cursor: PageCursor) = error("unused")

    override suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ) = error("unused")

    override suspend fun fetchReposters(
        threadId: String,
        cursor: PageCursor,
    ) = error("unused")
}

private class FakeUserRepository(
    private val currentUserId: String,
) : UserRepository {
    var fetchUserHandler: (suspend (String?, String?) -> AppResult<User, AppError>)? = null
    val currentUserState = MutableStateFlow<CurrentUser?>(currentUser(currentUserId))
    override val currentUser: Flow<CurrentUser?> = currentUserState
    val userResults = ArrayDeque<AppResult<User, AppError>>()
    val fetchUserCalls = mutableListOf<Pair<String?, String?>>()
    val followCalls = mutableListOf<String>()
    val unfollowCalls = mutableListOf<String>()
    var followResult: AppResult<FollowState, AppError> = AppResult.Success(FollowState(true))
    var unfollowResult: AppResult<FollowState, AppError> = AppResult.Success(FollowState(false))
    var currentUserFetches = 0

    override suspend fun fetchUser(
        id: String?,
        username: String?,
    ): AppResult<User, AppError> {
        fetchUserCalls += id to username
        fetchUserHandler?.let { return it(id, username) }
        return userResults.removeFirstOrNull() ?: AppResult.Success(User.EMPTY.copy(id = id ?: currentUserId))
    }

    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> {
        currentUserFetches++
        return AppResult.Success(currentUserState.value ?: currentUser(currentUserId))
    }

    override suspend fun fetchFollowRequests(cursor: PageCursor) = error("Unexpected follow requests")

    override suspend fun manageFollower(
        userId: String,
        action: FollowerAction,
    ) = error("Unexpected review")

    override suspend fun follow(userId: String): AppResult<FollowState, AppError> {
        followCalls += userId
        return followResult
    }

    override suspend fun unfollow(userId: String): AppResult<FollowState, AppError> {
        unfollowCalls += userId
        return unfollowResult
    }

    override suspend fun fetchFollowers(
        userId: String,
        cursor: PageCursor,
    ) = AppResult.Success(PagedResult.empty<User>())

    override suspend fun fetchFollowing(
        userId: String,
        cursor: PageCursor,
    ) = AppResult.Success(PagedResult.empty<User>())

    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun checkUsernameAvailable(username: String) = AppResult.Success(true)

    override suspend fun updateUsername(username: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun updateEmail(email: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun updatePhone(phone: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun uploadProfilePhoto(localPath: String) = AppResult.Success("")

    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = AppResult.Success(Unit)
}

private class DeferredProfileReply<T> {
    private var continuation: Continuation<AppResult<T, AppError>>? = null

    suspend fun await(): AppResult<T, AppError> = suspendCoroutine { continuation = it }

    fun success(value: T) {
        val waiting = checkNotNull(continuation)
        continuation = null
        waiting.resume(AppResult.Success(value))
    }
}

private class FakeBlockingRepository : BlockingRepository {
    val blockCalls = mutableListOf<String>()
    val unblockCalls = mutableListOf<String>()
    var blockResult: EmptyResult<AppError> = AppResult.Success(Unit)
    var unblockResult: EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = AppResult.Success(persistentListOf())

    override suspend fun block(userId: String): EmptyResult<AppError> {
        blockCalls += userId
        return blockResult
    }

    override suspend fun unblock(userId: String): EmptyResult<AppError> {
        unblockCalls += userId
        return unblockResult
    }
}

internal fun currentUser(id: String): CurrentUser =
    CurrentUser(
        user = User.EMPTY.copy(id = id),
        email = "",
        phone = null,
        permissions =
            UserPermissions(
                canPostStory = false,
                canSendAnonymousReply = false,
                canExtendMedia = false,
                isPlusSubscriber = false,
            ),
        settings =
            UserSettings(
                onlyRegisteredCanMessage = false,
                onlyVerifiedCanMessage = false,
                filterProfanity = false,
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
