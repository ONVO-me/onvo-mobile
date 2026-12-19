package me.onvo.presentation.feature.social

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FeedRepository
import me.onvo.presentation.feature.profile.CollectionDispatchers
import me.onvo.presentation.feature.profile.CommentsRepositoryFake

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleListViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val models = mutableListOf<PeopleListViewModel>()

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun cleanup() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun createModel(repo: FakeInteractionsFeedRepository) =
        PeopleListViewModel(repo, CollectionDispatchers(dispatcher)).also { models += it }

    @Test
    fun loadsInitialTabLazilySwitchesTabsAndPagesIndependently() =
        runTest(dispatcher) {
            val repo = FakeInteractionsFeedRepository()
            val vm = createModel(repo)

            vm.onIntent(PeopleListContract.Intent.Bind("m1", PeopleListTab.Likes))
            assertEquals(1, repo.likerCalls.size)
            assertEquals(0, repo.reposterCalls.size)

            val cursor2 = PageCursor.Offset(offset = 20, limit = 20)
            repo.likerCalls[0].success(listOf(user("u1"), user("u2")), next = cursor2, hasMore = true)
            assertEquals(listOf("u1", "u2"), vm.state.value.likes.users.map { it.id })
            assertTrue(vm.state.value.likes.hasMore)

            // Switch to Reposts — lazy loads reposters once.
            vm.onIntent(PeopleListContract.Intent.TabSelected(PeopleListTab.Reposts))
            assertEquals(1, repo.reposterCalls.size)
            repo.reposterCalls[0].success(listOf(user("r1")), next = null, hasMore = false)
            assertEquals(listOf("r1"), vm.state.value.reposts.users.map { it.id })
            assertFalse(vm.state.value.reposts.hasMore)

            // Switch back to Likes — does not refetch page 1, pages from cursor2 with dedup.
            vm.onIntent(PeopleListContract.Intent.TabSelected(PeopleListTab.Likes))
            assertEquals(1, repo.likerCalls.size)
            vm.onIntent(PeopleListContract.Intent.LoadMore)
            assertEquals(2, repo.likerCalls.size)
            assertEquals(cursor2, repo.likerCalls[1].cursor)
            repo.likerCalls[1].success(listOf(user("u2"), user("u3")), next = null, hasMore = false)
            assertEquals(listOf("u1", "u2", "u3"), vm.state.value.likes.users.map { it.id })
            assertFalse(vm.state.value.likes.hasMore)
        }

    @Test
    fun paginationErrorRemainsRetryableWithoutStoppingHasMore() =
        runTest(dispatcher) {
            val repo = FakeInteractionsFeedRepository()
            val vm = createModel(repo)

            vm.onIntent(PeopleListContract.Intent.Bind("m1", PeopleListTab.Likes))
            val cursor2 = PageCursor.Offset(offset = 20, limit = 20)
            repo.likerCalls[0].success(listOf(user("u1")), next = cursor2, hasMore = true)

            vm.onIntent(PeopleListContract.Intent.LoadMore)
            repo.likerCalls[1].failure()

            assertTrue(vm.state.value.likes.hasMore)
            assertNotNull(vm.state.value.likes.loadMoreError)
            assertFalse(vm.state.value.likes.isLoadingMore)

            // Passive scroll LoadMore does not loop while loadMoreError is set.
            vm.onIntent(PeopleListContract.Intent.LoadMore)
            assertEquals(2, repo.likerCalls.size)

            // Explicit RetryLoadMore resumes from cursor2.
            vm.onIntent(PeopleListContract.Intent.RetryLoadMore)
            assertEquals(3, repo.likerCalls.size)
            assertEquals(cursor2, repo.likerCalls[2].cursor)
            repo.likerCalls[2].success(listOf(user("u2")), next = null, hasMore = false)
            assertNull(vm.state.value.likes.loadMoreError)
            assertEquals(listOf("u1", "u2"), vm.state.value.likes.users.map { it.id })
        }

    @Test
    fun rebindToDifferentMessageDiscardsStaleInFlightResponse() =
        runTest(dispatcher) {
            val repo = FakeInteractionsFeedRepository()
            val vm = createModel(repo)

            vm.onIntent(PeopleListContract.Intent.Bind("m1", PeopleListTab.Likes))
            vm.onIntent(PeopleListContract.Intent.Bind("m2", PeopleListTab.Reposts))

            repo.likerCalls[0].success(listOf(user("stale")), next = null, hasMore = false)
            assertTrue(vm.state.value.likes.users.isEmpty())

            repo.reposterCalls[0].success(listOf(user("fresh")), next = null, hasMore = false)
            assertEquals(PeopleListTab.Reposts, vm.state.value.selectedTab)
            assertEquals(listOf("fresh"), vm.state.value.reposts.users.map { it.id })
        }
}

private data class PagedUserCall(
    val id: String,
    val cursor: PageCursor,
    val deferred: CompletableDeferred<AppResult<PagedResult<User>, AppError>> = CompletableDeferred(),
) {
    fun success(
        items: List<User>,
        next: PageCursor?,
        hasMore: Boolean,
    ) = deferred.complete(AppResult.success(PagedResult(items.toPersistentList(), next, hasMore)))

    fun failure() = deferred.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class FakeInteractionsFeedRepository : FeedRepository by CommentsRepositoryFake() {
    val likerCalls = mutableListOf<PagedUserCall>()
    val reposterCalls = mutableListOf<PagedUserCall>()

    override suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> {
        val call = PagedUserCall(postId, cursor)
        likerCalls += call
        return call.deferred.await()
    }

    override suspend fun fetchReposters(
        messageId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> {
        val call = PagedUserCall(messageId, cursor)
        reposterCalls += call
        return call.deferred.await()
    }
}

private fun user(id: String) = User.EMPTY.copy(id = id, username = "user_$id", fullName = "User $id")
