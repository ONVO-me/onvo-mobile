package me.onvo.presentation.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.presentation.feature.profile.CollectionDispatchers
import me.onvo.presentation.feature.profile.PeopleRepositoryFake

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val models = mutableListOf<SearchViewModel>()

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun cleanup() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun model(
        search: SearchFake,
        users: FollowFake,
    ) = SearchViewModel(
        SavedStateHandle(),
        search,
        users,
        CollectionDispatchers(dispatcher),
    ).also { models += it }

    private fun TestScope.query(
        model: SearchViewModel,
        value: String,
    ) {
        model.onIntent(SearchContract.Intent.QueryChanged(value))
        advanceTimeBy(SearchViewModel.DEBOUNCE_MS + 1)
        runCurrent()
    }

    @Test
    fun debouncesSearchBy280msAndCancelsSupersededQuery() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)

            model.onIntent(SearchContract.Intent.QueryChanged("al"))
            advanceTimeBy(200)
            runCurrent()
            assertEquals(0, search.requests.size)

            model.onIntent(SearchContract.Intent.QueryChanged("alice"))
            advanceTimeBy(200)
            runCurrent()
            assertEquals(0, search.requests.size)

            advanceTimeBy(81)
            runCurrent()
            assertEquals(1, search.requests.size)
            assertEquals("alice", search.requests[0].query)
        }

    @Test
    fun searchErrorIsDistinctFromEmptyResultsAndRetryRecovers() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)

            query(model, "alice")
            search.requests[0].failure()

            assertFalse(model.state.value.isLoading)
            assertTrue(model.state.value.results.isEmpty())
            assertNotNull(model.state.value.error)

            model.onIntent(SearchContract.Intent.RetrySearch)
            assertEquals(2, search.requests.size)
            assertNull(model.state.value.error)
            assertTrue(model.state.value.isLoading)

            search.requests[1].success(person("a"))
            assertFalse(model.state.value.isLoading)
            assertNull(model.state.value.error)
            assertEquals(listOf("a"), model.state.value.results.map { it.id })
        }

    @Test
    fun loadsTwelveSuggestedUsersAndSupportsRetryAndInlineFollow() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)

            model.onIntent(SearchContract.Intent.LoadSuggested())
            assertEquals(1, search.suggestedRequests.size)
            assertEquals(12, search.suggestedRequests[0].limit)
            search.suggestedRequests[0].failure()
            assertNotNull(model.state.value.suggestedError)

            model.onIntent(SearchContract.Intent.LoadSuggested(force = true))
            assertEquals(2, search.suggestedRequests.size)
            search.suggestedRequests[1].success(person("s1"), person("s1"), person("s2"))
            assertNull(model.state.value.suggestedError)
            assertEquals(listOf("s1", "s2"), model.state.value.suggested.map { it.id })

            model.onIntent(SearchContract.Intent.FollowToggled("s1"))
            users.requests[0].success()
            assertTrue(model.state.value.suggested[0].isFollowing)
            assertFalse(model.state.value.suggested[1].isFollowing)
        }

    @Test
    fun pendingFollowCanBeCancelledWithoutBecomingAFollower() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            users.requests[0].success(requested = true)
            assertFalse(model.state.value.results.single().isFollowing)
            assertTrue(model.state.value.results.single().followRequested)
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            assertFalse(users.requests[1].follow)
            users.requests[1].success()
            assertFalse(model.state.value.results.single().followRequested)
        }

    @Test
    fun followsOnlyAfterConfirmationWithoutRemovingOrRefetchingRows() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"), person("b"))
            repeat(3) { model.onIntent(SearchContract.Intent.FollowToggled("a")) }
            assertEquals(1, users.requests.size)
            assertFalse(model.state.value.results[0].isFollowing)
            assertEquals(setOf("a"), model.state.value.pendingFollowIds)
            assertEquals(listOf("a", "b"), model.state.value.results.map { it.id })
            users.requests[0].success()
            assertTrue(model.state.value.results[0].isFollowing)
            assertFalse(model.state.value.results[1].isFollowing)
            assertTrue(model.state.value.pendingFollowIds.isEmpty())
            assertEquals(listOf("a", "b"), model.state.value.results.map { it.id })
            assertEquals(1, search.requests.size, "Following must not reload or remove the current rows")
            assertEquals(SearchContract.Effect.FollowUpdated, model.effect.first())
        }

    @Test
    fun failedFollowKeepsOriginalStateReportsFailureAndAllowsRetry() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            users.requests[0].failure()
            assertFalse(model.state.value.results.single().isFollowing)
            assertTrue(model.state.value.pendingFollowIds.isEmpty())
            assertEquals(SearchContract.Effect.FollowFailed, model.effect.first())
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            users.requests[1].success()
            assertTrue(users.requests.all { it.follow })
            assertTrue(model.state.value.results.single().isFollowing)
        }

    @Test
    fun failedUnfollowKeepsFollowingAndConfirmedRetryKeepsTheRow() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a", following = true))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            assertTrue(model.state.value.results.single().isFollowing)
            users.requests[0].failure()
            assertTrue(model.state.value.results.single().isFollowing)
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            users.requests[1].success()
            assertFalse(users.requests[1].follow)
            assertEquals("a", model.state.value.results.single().id)
            assertFalse(model.state.value.results.single().isFollowing)
        }

    @Test
    fun staleSearchCannotUndoConfirmedFollowButLaterSearchCanReadFreshState() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            query(model, "person a")
            users.requests[0].success()
            search.requests[1].success(person("a", following = false))
            assertTrue(model.state.value.results.single().isFollowing)
            query(model, "a changed elsewhere")
            search.requests[2].success(person("a", following = false))
            assertFalse(model.state.value.results.single().isFollowing)
        }

    @Test
    fun independentPendingUsersDoNotBlockOrRollbackEachOther() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"), person("b"))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            model.onIntent(SearchContract.Intent.FollowToggled("b"))
            assertEquals(setOf("a", "b"), model.state.value.pendingFollowIds)
            users.requests[1].success()
            users.requests[0].failure()
            assertEquals(listOf(false, true), model.state.value.results.map { it.isFollowing })
            assertTrue(model.state.value.pendingFollowIds.isEmpty())
            assertEquals(listOf("a", "b"), model.state.value.results.map { it.id })
        }

    @Test
    fun clearingSearchDuringFollowDoesNotReinsertAnOldResult() =
        runTest(dispatcher) {
            val search = SearchFake()
            val users = FollowFake()
            val model = model(search, users)
            query(model, "people")
            search.requests[0].success(person("a"))
            model.onIntent(SearchContract.Intent.FollowToggled("a"))
            model.onIntent(SearchContract.Intent.QueryChanged(""))
            users.requests[0].success()
            assertTrue(model.state.value.results.isEmpty())
            assertEquals("", model.state.value.query)
            assertTrue(model.state.value.pendingFollowIds.isEmpty())
            model.onIntent(SearchContract.Intent.FollowToggled("missing"))
            assertEquals(1, users.requests.size)
        }
}

private class SearchRequest(
    val query: String,
) {
    val response = CompletableDeferred<AppResult<ImmutableList<User>, AppError>>()

    fun success(vararg users: User) = response.complete(AppResult.success(users.toList().toPersistentList()))

    fun failure() = response.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class SuggestedRequest(
    val limit: Int,
) {
    val response = CompletableDeferred<AppResult<ImmutableList<User>, AppError>>()

    fun success(vararg users: User) = response.complete(AppResult.success(users.toList().toPersistentList()))

    fun failure() = response.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class SearchFake : SearchRepository {
    val requests = mutableListOf<SearchRequest>()
    val suggestedRequests = mutableListOf<SuggestedRequest>()

    override suspend fun searchUsers(query: String): AppResult<ImmutableList<User>, AppError> {
        val request = SearchRequest(query)
        requests += request
        return request.response.await()
    }

    override suspend fun suggestedUsers(limit: Int): AppResult<ImmutableList<User>, AppError> {
        val request = SuggestedRequest(limit)
        suggestedRequests += request
        return request.response.await()
    }
}

private data class FollowRequest(
    val id: String,
    val follow: Boolean,
    val response: CompletableDeferred<AppResult<FollowState, AppError>> = CompletableDeferred(),
) {
    fun success(requested: Boolean = false) =
        response.complete(AppResult.success(FollowState(follow && !requested, requested)))

    fun failure() = response.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class FollowFake : UserRepository by PeopleRepositoryFake() {
    val requests = mutableListOf<FollowRequest>()

    private suspend fun request(
        id: String,
        follow: Boolean,
    ): AppResult<FollowState, AppError> {
        val request = FollowRequest(id, follow)
        requests += request
        return request.response.await()
    }

    override suspend fun follow(userId: String) = request(userId, true)

    override suspend fun unfollow(userId: String) = request(userId, false)
}

private fun person(
    id: String,
    following: Boolean = false,
) = User.EMPTY.copy(id = id, username = id, fullName = id, isFollowing = following)
