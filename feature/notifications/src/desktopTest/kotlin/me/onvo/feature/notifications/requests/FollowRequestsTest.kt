package me.onvo.feature.notifications.requests

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.feature.notifications.FakeBadges
import me.onvo.feature.notifications.FakeFollows
import me.onvo.feature.notifications.FakeLive
import me.onvo.feature.notifications.LateChanges
import me.onvo.feature.notifications.leo
import me.onvo.feature.notifications.maya
import me.onvo.feature.notifications.offline

class FollowRequestsTest {
    private class Setup(
        scope: TestScope,
    ) {
        val follows = FakeFollows(listOf(maya, leo))
        val badges = FakeBadges(followRequests = 2)
        val requests = FollowRequests(follows, FakeLive(), badges, LateChanges(scope.backgroundScope), scope.backgroundScope)

        init {
            requests.start()
            scope.runCurrent()
        }

        suspend fun waiting() = requests.state
            .first()
            .rows
            .filterNot { it.isApproved }
            .map { it.person.username }

        val badge get() = badges.counts.value.followRequests
    }

    @Test
    fun anApprovedPersonStaysInPlaceToBeFollowedBack() = runTest {
        val setup = Setup(this)
        assertEquals(RequestOutcome.Done, setup.requests.approve(maya))
        val rows =
            setup.requests.state
                .first()
                .rows
        assertEquals(listOf(RequestRow(maya, isApproved = true), RequestRow(leo)), rows)
        assertEquals(1, setup.badge)
        assertEquals(
            1,
            setup.requests.state
                .first()
                .total,
        )
    }

    @Test
    fun aFailureBringsTheRequestAndTheBadgeBack() = runTest {
        val setup = Setup(this)
        setup.follows.accept = offline
        assertEquals(RequestOutcome.Failed, setup.requests.approve(maya))
        assertEquals(listOf("maya", "leo"), setup.waiting())
        assertEquals(2, setup.badge)
    }

    @Test
    fun aRequestThatWasTakenBackGoesAway() = runTest {
        val setup = Setup(this)
        setup.follows.accept = AppResult.Success(false)
        assertEquals(RequestOutcome.Gone, setup.requests.approve(maya))
        assertEquals(
            listOf(RequestRow(leo)),
            setup.requests.state
                .first()
                .rows,
        )
        assertEquals(1, setup.badge)
    }

    @Test
    fun decliningCanBeTakenBackBeforeTheServerHearsOfIt() = runTest {
        val setup = Setup(this)
        setup.requests.decline(maya) {}
        runCurrent()
        assertEquals(listOf("leo"), setup.waiting())
        assertEquals(1, setup.badge)
        assertTrue(setup.requests.undo(maya))
        advanceTimeBy(60_000)
        assertEquals(listOf("maya", "leo"), setup.waiting())
        assertEquals(2, setup.badge)
        assertEquals(emptyList(), setup.follows.calls)
    }

    @Test
    fun aDeclineIsSentAfterAWhileAndCanNotBeTakenBackThen() = runTest {
        val setup = Setup(this)
        setup.requests.decline(maya) {}
        advanceTimeBy(60_000)
        assertEquals(listOf("decline 7"), setup.follows.calls)
        assertFalse(setup.requests.undo(maya))
        assertEquals(listOf("leo"), setup.waiting())
    }

    @Test
    fun onlyTheLastDeclineWaits() = runTest {
        val setup = Setup(this)
        setup.requests.decline(maya) {}
        setup.requests.decline(leo) {}
        runCurrent()
        assertEquals(listOf("decline 7"), setup.follows.calls)
        assertEquals(emptyList(), setup.waiting())
    }

    @Test
    fun aRefusedDeclineComesBack() = runTest {
        val setup = Setup(this)
        setup.follows.decline = offline
        var failures = 0
        setup.requests.decline(maya) { failures++ }
        advanceTimeBy(60_000)
        assertEquals(1, failures)
        assertEquals(listOf("maya", "leo"), setup.waiting())
        assertEquals(2, setup.badge)
    }
}
