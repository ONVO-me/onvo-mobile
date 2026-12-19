package me.onvo.presentation.feature.social

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
class SuggestedUsersViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val models = mutableListOf<SuggestedUsersViewModel>()

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun cleanup() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun createModel(
        search: FakeCarouselSearchRepository,
        users: FakeCarouselUserRepository,
    ) = SuggestedUsersViewModel(search, users, CollectionDispatchers(dispatcher)).also { models += it }

    @Test
    fun loadsTenSuggestedUsersOnceAndTogglesFollowNonOptimistically() =
        runTest(dispatcher) {
            val search = FakeCarouselSearchRepository()
            val users = FakeCarouselUserRepository()
            val vm = createModel(search, users)

            vm.onIntent(SuggestedUsersContract.Intent.Load)
            assertEquals(1, search.suggestedLimits.size)
            assertEquals(10, search.suggestedLimits[0])

            search.suggestedDeferred.complete(
                AppResult.success(listOf(carouselUser("a"), carouselUser("a"), carouselUser("b")).toPersistentList()),
            )
            assertEquals(listOf("a", "b"), vm.state.value.users.map { it.id })

            // Subsequent Load is a no-op once populated.
            vm.onIntent(SuggestedUsersContract.Intent.Load)
            assertEquals(1, search.suggestedLimits.size)

            // Non-optimistic follow waits for confirmation.
            vm.onIntent(SuggestedUsersContract.Intent.FollowToggled("a"))
            assertFalse(vm.state.value.users[0].isFollowing)
            assertEquals(setOf("a"), vm.state.value.pendingFollowIds)

            users.calls[0].completeSuccess(requested = false)
            assertTrue(vm.state.value.users[0].isFollowing)
            assertTrue(vm.state.value.pendingFollowIds.isEmpty())
            assertEquals(SuggestedUsersContract.Effect.FollowUpdated, vm.effect.first())
        }

    @Test
    fun failedFollowKeepsStateUnchangedAndEmitsFollowFailed() =
        runTest(dispatcher) {
            val search = FakeCarouselSearchRepository()
            val users = FakeCarouselUserRepository()
            val vm = createModel(search, users)

            vm.onIntent(SuggestedUsersContract.Intent.Load)
            search.suggestedDeferred.complete(AppResult.success(listOf(carouselUser("a")).toPersistentList()))

            vm.onIntent(SuggestedUsersContract.Intent.FollowToggled("a"))
            users.calls[0].completeFailure()

            assertFalse(vm.state.value.users.single().isFollowing)
            assertTrue(vm.state.value.pendingFollowIds.isEmpty())
            assertEquals(SuggestedUsersContract.Effect.FollowFailed, vm.effect.first())
        }
}

private class FakeCarouselSearchRepository : SearchRepository {
    val suggestedLimits = mutableListOf<Int>()
    val suggestedDeferred = CompletableDeferred<AppResult<ImmutableList<User>, AppError>>()

    override suspend fun searchUsers(query: String) = error("Unexpected search")

    override suspend fun suggestedUsers(limit: Int): AppResult<ImmutableList<User>, AppError> {
        suggestedLimits += limit
        return suggestedDeferred.await()
    }
}

private data class CarouselFollowCall(
    val userId: String,
    val follow: Boolean,
    val deferred: CompletableDeferred<AppResult<FollowState, AppError>> = CompletableDeferred(),
) {
    fun completeSuccess(requested: Boolean) =
        deferred.complete(AppResult.success(FollowState(follow && !requested, requested)))

    fun completeFailure() = deferred.complete(AppResult.failure(AppError.Network.NoConnection()))
}

private class FakeCarouselUserRepository : UserRepository by PeopleRepositoryFake() {
    val calls = mutableListOf<CarouselFollowCall>()

    override suspend fun follow(userId: String): AppResult<FollowState, AppError> {
        val call = CarouselFollowCall(userId, true)
        calls += call
        return call.deferred.await()
    }

    override suspend fun unfollow(userId: String): AppResult<FollowState, AppError> {
        val call = CarouselFollowCall(userId, false)
        calls += call
        return call.deferred.await()
    }
}

private fun carouselUser(id: String) = User.EMPTY.copy(id = id, username = id, fullName = id)
