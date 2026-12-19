package me.onvo.presentation.feature.profile

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.repository.FollowerAction

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilePeopleViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()
    private fun viewModel(repository: PeopleRepositoryFake) = ProfilePeopleViewModel(repository, CollectionDispatchers(dispatcher))

    @Test fun rapidTabSwitchesKeepSeparateRowsAndDoNotDuplicatePendingReads() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        model.open("owner", false)
        model.select(true); model.select(false); model.select(true)
        assertEquals(listOf(false, true), repository.requests.map { it.following })
        assertTrue(model.state.value.page.loading)
        repository.requests[1].reply.success(collectionUser("followee"))
        repository.requests[0].reply.success(collectionUser("follower"))
        assertTrue(model.state.value.following)
        assertEquals(listOf("followee"), model.state.value.page.rows.map { it.id })
        model.select(false)
        assertEquals(listOf("follower"), model.state.value.page.rows.map { it.id })
        assertEquals(2, repository.requests.size, "A loaded tab keeps its own result")
    }

    @Test fun lateResponseForReplacedProfileCannotPolluteEitherTab() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        model.open("old-owner", false); model.select(true)
        model.open("new-owner", true)
        repository.requests[2].reply.success(collectionUser("new-person"))
        repository.requests[0].reply.success(collectionUser("old-follower"))
        repository.requests[1].reply.success(collectionUser("old-followee"))
        assertEquals(listOf("new-person"), model.state.value.page.rows.map { it.id })
        assertFalse(model.state.value.followers.loaded)
        model.select(false)
        assertEquals("new-owner", repository.requests[3].userId)
        repository.requests[3].reply.success()
        assertTrue(model.state.value.page.loaded)
        assertTrue(model.state.value.page.rows.isEmpty())
    }

    @Test fun refreshDropsAnOlderResponseEvenWhenTheTransportIgnoresCancellation() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        model.open("owner", false); model.refresh()
        repository.requests[1].reply.success(collectionUser("fresh"))
        repository.requests[0].reply.success(collectionUser("stale"))
        assertEquals(listOf("fresh"), model.state.value.page.rows.map { it.id })
        assertFalse(model.state.value.page.loading)
    }

    @Test fun pagingDeduplicatesRowsAndStopsOnRepeatedCursor() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        val next = PageCursor.Offset(20)
        model.open("owner", false)
        repository.requests[0].reply.success(collectionUser("1"), collectionUser("2"), next = next)
        model.more(); model.more()
        assertEquals(2, repository.requests.size)
        assertEquals(next, repository.requests[1].cursor)
        assertEquals(listOf("1", "2"), model.state.value.page.rows.map { it.id }, "Loaded rows stay visible while paging")
        repository.requests[1].reply.success(collectionUser("2"), collectionUser("3"), next = next, hasMore = true)
        assertEquals(listOf("1", "2", "3"), model.state.value.page.rows.map { it.id })
        assertFalse(model.state.value.page.hasMore)
        model.more()
        assertEquals(2, repository.requests.size)
    }

    @Test fun pageFailureKeepsRowsAndRetriesTheFailedCursorOnlyOnRequest() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        val next = PageCursor.Offset(20)
        model.open("owner", true)
        repository.requests[0].reply.success(collectionUser("1"), next = next)
        model.more(); repository.requests[1].reply.failure()
        assertTrue(model.state.value.page.error)
        assertTrue(model.state.value.page.failedMore)
        assertEquals(listOf("1"), model.state.value.page.rows.map { it.id })
        model.more()
        assertEquals(2, repository.requests.size, "Scroll callbacks do not loop on an error")
        model.retry()
        assertEquals(next, repository.requests[2].cursor)
        repository.requests[2].reply.success(collectionUser("2"))
        assertEquals(listOf("1", "2"), model.state.value.page.rows.map { it.id })
        assertFalse(model.state.value.page.error)
    }

    @Test fun initialFailureRetryAndMissingContinuationBecomeHonestTerminalStates() {
        val repository = PeopleRepositoryFake()
        val model = viewModel(repository)
        model.open("owner", false); repository.requests[0].reply.failure()
        assertTrue(model.state.value.page.error)
        assertFalse(model.state.value.page.loaded)
        model.retry()
        assertEquals(PageCursor.FirstPage, repository.requests[1].cursor)
        repository.requests[1].reply.success(hasMore = true, next = null)
        assertTrue(model.state.value.page.loaded)
        assertFalse(model.state.value.page.error)
        assertFalse(model.state.value.page.hasMore)
        model.more()
        assertEquals(2, repository.requests.size)
    }

    @Test fun ownProfileRemovesFollowerAndSurfacesFailureWithoutDroppingRow() = runTest {
        val repository = PeopleRepositoryFake(currentUserId = "owner")
        val model = viewModel(repository)
        model.open("owner", false)
        repository.requests[0].reply.success(collectionUser("1"), collectionUser("2"))
        assertTrue(model.state.value.isOwnProfile)

        model.removeFollower("1")
        assertEquals(listOf("1" to FollowerAction.Remove), repository.managedFollowers)
        assertEquals(listOf("2"), model.state.value.followers.rows.map { it.id })
        assertFalse(model.state.value.isRemoving)

        repository.manageFollowerResult = AppResult.Failure(AppError.Network.ClientError(500, "Server error"))
        var captured: ProfilePeopleEffect? = null
        val collector = launch {
            captured = model.effect.first()
        }
        model.removeFollower("2")
        collector.join()
        assertEquals(listOf("2"), model.state.value.followers.rows.map { it.id })
        assertFalse(model.state.value.isRemoving)
        val err = assertIs<ProfilePeopleEffect.ShowError>(captured)
        assertEquals("Server error", err.message)
    }
}
