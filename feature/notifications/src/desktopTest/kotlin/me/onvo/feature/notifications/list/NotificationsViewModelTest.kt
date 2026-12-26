package me.onvo.feature.notifications.list

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.paging.PagedPhase
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.AppNotification.State
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.people.FollowState
import me.onvo.domain.session.SessionState
import me.onvo.feature.notifications.AlertMessage
import me.onvo.feature.notifications.FakeBadges
import me.onvo.feature.notifications.FakeFollows
import me.onvo.feature.notifications.FakeLive
import me.onvo.feature.notifications.FakeNotices
import me.onvo.feature.notifications.FakePeople
import me.onvo.feature.notifications.FakePreferences
import me.onvo.feature.notifications.FakeSession
import me.onvo.feature.notifications.FakeShade
import me.onvo.feature.notifications.LateChanges
import me.onvo.feature.notifications.maya
import me.onvo.feature.notifications.notice
import me.onvo.feature.notifications.offline
import me.onvo.feature.notifications.push.AlertCenter
import me.onvo.feature.notifications.requests.FollowRequests
import me.onvo.feature.notifications.start
import me.onvo.navigation.Route
import me.onvo.platform.push.PushAccess
import me.onvo.platform.push.PushPermission

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun before() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun after() = Dispatchers.resetMain()

    private class FakePermission(
        now: PushAccess,
    ) : PushPermission {
        var answer = PushAccess.Granted
        var settings = 0
        override val access = MutableStateFlow(now)

        override fun refresh() = Unit

        override suspend fun request(): PushAccess {
            access.value = answer
            return answer
        }

        override fun openSettings() {
            settings++
        }
    }

    private class Setup(
        scope: TestScope,
        val notices: FakeNotices,
        val session: FakeSession = FakeSession(),
        val preferences: FakePreferences = FakePreferences(),
        people: FakePeople = FakePeople(),
        val permission: FakePermission = FakePermission(PushAccess.Granted),
    ) {
        val live = FakeLive()
        val badges = FakeBadges()
        val follows = FakeFollows()
        var now: Instant = start
        val clock =
            object : Clock {
                override fun now() = now
            }
        private var hiddenUntil = 0L
        private val marker =
            object : Marker {
                override fun get() = hiddenUntil

                override fun set(value: Long) {
                    hiddenUntil = value
                }
            }
        private val late = LateChanges(scope.backgroundScope)
        val effects = mutableListOf<NotificationsEffect>()
        val model =
            NotificationsViewModel(
                notices = notices,
                around = NoticeSurroundings(session, live, badges, AlertCenter(FakeShade(), ChatPresence()), preferences, people),
                late = late,
                prompts = PushPrompts(permission, marker, clock),
                requestsOf = { FollowRequests(follows, live, badges, late, it) },
                clock = clock,
                time = scope.testScheduler.timeSource,
                zone = "UTC",
            )
        val state get() = model.state.value
        val ids get() = state.page.sections.flatMap { section -> section.rows.map { it.id } }

        init {
            scope.backgroundScope.launch { model.effects.collect(effects::add) }
            scope.runCurrent()
        }

        fun row(id: String): AppNotification = state.page.sections
            .flatMap { it.rows }
            .first { it.id == id }
    }

    /** The view model lives longer than a test unless somebody ends it. */
    private fun test(body: suspend TestScope.(MutableList<Setup>) -> Unit) = runTest(dispatcher) {
        val made = mutableListOf<Setup>()
        try {
            body(made)
        } finally {
            made.forEach { it.model.viewModelScope.cancel() }
        }
    }

    private val rows = listOf(notice("1"), notice("2", Kind.Reply), notice("3", Kind.Repost, State.Read))

    @Test
    fun aGuestSeesNoListAndNobodyAsksTheServer() = test { made ->
        val setup = Setup(this, FakeNotices(rows), FakeSession(SessionState.Guest)).also(made::add)
        assertEquals(Viewer.Guest, setup.state.viewer)
        assertEquals(0, setup.notices.loads)
        setup.session.state.value = FakeSession().state.value
        runCurrent()
        assertEquals(listOf("1", "2", "3"), setup.ids)
    }

    @Test
    fun aTapOpensAndReads() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.model.onIntent(NotificationsIntent.Open(setup.row("1")))
        runCurrent()
        assertEquals(NotificationsEffect.Go(NoticeTarget.Page(Route.Thread("20"))), setup.effects.single())
        assertEquals(State.Read, setup.row("1").state)
        assertEquals(listOf("read 1"), setup.notices.calls)
    }

    @Test
    fun aRowThatIsReadIsNotReadAgain() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.model.onIntent(NotificationsIntent.Open(setup.row("3")))
        runCurrent()
        assertEquals(emptyList(), setup.notices.calls)
    }

    @Test
    fun readingEverythingShowsAtOnceInAllListsAndComesBackOnFailure() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.model.onIntent(NotificationsIntent.Choose(NotificationFilter.Likes))
        runCurrent()
        assertTrue(setup.state.hasUnread)
        setup.notices.failure = offline
        setup.model.onIntent(NotificationsIntent.MarkAllRead)
        runCurrent()
        assertTrue(setup.state.hasUnread)
        assertEquals(NotificationsEffect.Say(AlertMessage.Failed), setup.effects.last())
        setup.notices.failure = null
        setup.model.onIntent(NotificationsIntent.MarkAllRead)
        runCurrent()
        assertFalse(setup.state.hasUnread)
        setup.model.onIntent(NotificationsIntent.Choose(NotificationFilter.All))
        assertFalse(setup.state.hasUnread)
    }

    @Test
    fun aRemovedRowCanComeBackUntilTheServerKnows() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        val row = setup.row("2")
        setup.model.onIntent(NotificationsIntent.Remove(row))
        runCurrent()
        assertEquals(listOf("1", "3"), setup.ids)
        setup.model.onIntent(NotificationsIntent.UndoRemove(row))
        advanceTimeBy(60_000)
        assertEquals(listOf("1", "2", "3"), setup.ids)
        assertEquals(emptyList(), setup.notices.calls)
    }

    @Test
    fun quickRemovalsAllReachTheServer() = test { made ->
        val setup = Setup(this, FakeNotices((1..12).map { notice("$it") })).also(made::add)
        for (row in setup.state.page.sections
            .flatMap { it.rows }) {
            setup.model.onIntent(NotificationsIntent.Remove(row))
        }
        advanceTimeBy(60_000)
        assertEquals((1..12).map { "remove $it" }, setup.notices.calls)
        assertEquals(emptyList(), setup.ids)
    }

    @Test
    fun aFailedRemovalPutsTheRowBackInItsPlace() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.notices.failure = offline
        setup.model.onIntent(NotificationsIntent.Remove(setup.row("2")))
        advanceTimeBy(60_000)
        assertEquals(listOf("1", "2", "3"), setup.ids)
        assertEquals(NotificationsEffect.Say(AlertMessage.Failed), setup.effects.last())
    }

    // Switches

    @Test
    fun turningAKindOffHidesItsRowsAndKeepsAllOthers() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.model.onIntent(NotificationsIntent.TurnOff(NotificationPreference.Likes))
        runCurrent()
        assertEquals(listOf("2", "3"), setup.ids)
        assertEquals(NotificationsEffect.Say(AlertMessage.KindOff), setup.effects.last())
    }

    @Test
    fun aRefusedSwitchKeepsTheRows() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.preferences.failure = offline
        setup.model.onIntent(NotificationsIntent.TurnOff(NotificationPreference.Likes))
        runCurrent()
        assertEquals(listOf("1", "2", "3"), setup.ids)
        assertEquals(NotificationsEffect.Say(AlertMessage.Failed), setup.effects.last())
    }

    @Test
    fun aPageOfHiddenRowsLooksFurtherButNotForever() = test { made ->
        val likes = (1..200).map { notice("$it") }
        val setup = Setup(this, FakeNotices(likes), preferences = FakePreferences(NotificationPreference.Likes)).also(made::add)
        assertEquals(3, setup.notices.loads)
        assertFalse(setup.state.page.looksFurther)
    }

    // Live

    @Test
    fun newsShowAtOnceAtTheTop() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.notices.rows = listOf(notice("9")) + rows
        setup.live.counts.value = AccountCounts(unreadNotifications = 1)
        setup.live.news.emit(AccountTopics.Notifications)
        runCurrent()
        assertEquals("9", setup.ids.first())
        assertFalse(setup.state.hasUpdates)
    }

    @Test
    fun newsDoNotMoveAReaderFurtherDown() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        setup.model.onIntent(NotificationsIntent.AtTop(false))
        setup.notices.rows = listOf(notice("9")) + rows
        setup.live.counts.value = AccountCounts(unreadNotifications = 1)
        setup.live.news.emit(AccountTopics.Notifications)
        runCurrent()
        assertEquals("1", setup.ids.first())
        assertTrue(setup.state.hasUpdates)
        setup.model.onIntent(NotificationsIntent.ShowUpdates)
        runCurrent()
        assertEquals("9", setup.ids.first())
        assertFalse(setup.state.hasUpdates)
    }

    @Test
    fun theOwnChangeIsNoNews() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        val before = setup.notices.loads
        setup.model.onIntent(NotificationsIntent.MarkRead(setup.row("1")))
        setup.live.news.emit(AccountTopics.Notifications)
        runCurrent()
        assertEquals(before, setup.notices.loads)
    }

    @Test
    fun theBellIsOnlySeenWhileThePageIsInFront() = test { made ->
        val setup = Setup(this, FakeNotices(rows)).also(made::add)
        assertEquals(0, setup.badges.seen)
        setup.model.onIntent(NotificationsIntent.Visible(true))
        assertEquals(1, setup.badges.seen)
    }

    // Failures

    @Test
    fun aFirstPageThatFailsCanBeTriedAgain() = test { made ->
        val setup = Setup(this, FakeNotices(rows).apply { failure = offline }).also(made::add)
        assertTrue(setup.state.page.list.phase is PagedPhase.Failed)
        setup.notices.failure = null
        setup.model.onIntent(NotificationsIntent.Retry)
        runCurrent()
        assertEquals(listOf("1", "2", "3"), setup.ids)
    }

    // Follow back

    @Test
    fun aNewFollowerCanBeFollowedBackOnceTheRelationIsKnown() = test { made ->
        val follow = notice("5", Kind.Follow, destination = AppNotification.Destination.Profile("maya"))
        val people = FakePeople(followers = listOf(maya.with(FollowState.None)))
        val setup = Setup(this, FakeNotices(listOf(follow)), people = people).also(made::add)
        assertEquals(FollowState.None, setup.state.follows["7"])
    }

    // Push

    @Test
    fun aNoToPushHidesTheCardForAMonth() = test { made ->
        val setup = Setup(this, FakeNotices(rows), permission = FakePermission(PushAccess.Askable)).also(made::add)
        assertEquals(PushPrompt.Ask, setup.state.push)
        setup.permission.answer = PushAccess.Denied
        setup.model.onIntent(NotificationsIntent.AllowPush)
        runCurrent()
        assertEquals(PushPrompt.None, setup.state.push)
        setup.now += 31.days
        setup.model.onIntent(NotificationsIntent.Visible(true))
        assertEquals(PushPrompt.Settings, setup.state.push)
        setup.model.onIntent(NotificationsIntent.AllowPush)
        runCurrent()
        assertEquals(1, setup.permission.settings)
    }

    @Test
    fun aBuildWithoutKeysNeverAsks() = test { made ->
        val setup = Setup(this, FakeNotices(rows), permission = FakePermission(PushAccess.Unavailable)).also(made::add)
        assertEquals(PushPrompt.None, setup.state.push)
    }
}
