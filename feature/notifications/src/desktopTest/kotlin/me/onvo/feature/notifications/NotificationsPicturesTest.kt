package me.onvo.feature.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Destination
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.AppNotification.State
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.feature.notifications.list.NoticePage
import me.onvo.feature.notifications.list.NoticeSection
import me.onvo.feature.notifications.list.NoticeSwitches
import me.onvo.feature.notifications.list.NotificationsScreen
import me.onvo.feature.notifications.list.NotificationsState
import me.onvo.feature.notifications.list.PushPrompt
import me.onvo.feature.notifications.list.Viewer
import me.onvo.feature.notifications.requests.FollowRequestsScreen
import me.onvo.feature.notifications.requests.FollowRequestsState
import me.onvo.feature.notifications.requests.RequestRow
import me.onvo.feature.notifications.requests.RequestsState
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class NotificationsPicturesTest {
    private val now = Clock.System.now()
    private val sana = Author(id = "9", username = "sana.k", displayName = "سناء")
    private val long =
        Author(id = "10", username = "bartholomew_featherstonehaugh", displayName = "Bartholomew Featherstonehaugh-Cholmondeley the Third")

    private val everything =
        listOf(
            notice("1", Kind.StoryLike, actors = listOf(maya, leo), count = 5, destination = Destination.Story("1"), at = now - 2.minutes)
                .copy(preview = null),
            notice("2", Kind.Reply, destination = Destination.Post("20", "31"), at = now - 9.minutes)
                .copy(preview = "The third level is impossible without the double jump. How did you even test that?"),
            notice("3", Kind.Follow, actors = listOf(sana), destination = Destination.Profile("sana.k"), at = now - 31.minutes)
                .copy(preview = null),
            notice("4", Kind.RoomReady, State.Seen, listOf(leo), at = now - 50.minutes).copy(preview = "Word Storm"),
            notice("5", Kind.Question, State.Read, listOf(long), destination = Destination.Question("5"), at = now - 26.hours)
                .copy(preview = "ما هي لعبتك المفضلة هذا العام؟"),
            notice("6", Kind.GameComment, State.Read, listOf(leo), destination = Destination.Game("word-storm", "4"), at = now - 27.hours)
                .copy(preview = "Same here, the timer feels too short."),
            notice("7", Kind.Repost, State.Read, listOf(maya, leo, sana), count = 3, at = now - 3.days),
            notice("8", Kind.Like, State.Read, listOf(maya, leo), count = 24, at = now - 4.days),
            notice("9", Kind.Like, State.Read, destination = null, at = now - 20.days),
            notice(
                "10",
                Kind.StoryView,
                State.Read,
                listOf(sana),
                destination = Destination.Story("1"),
                at = now - 21.days,
            ).copy(preview = null),
        )

    private fun state(
        rows: List<AppNotification> = everything,
        change: NotificationsState.() -> NotificationsState = { this },
    ): NotificationsState {
        val list = PagedState(items = rows.toImmutableList(), phase = PagedPhase.Loaded)
        return NotificationsState(
            viewer = Viewer.Member,
            pages = persistentMapOf(NotificationFilter.All to NoticePage(NoticeSection.of(rows, now), list)),
            follows = persistentMapOf("9" to FollowState.None),
            switches = NoticeSwitches(isLoaded = true),
        ).change()
    }

    private fun requests(vararg rows: RequestRow) =
        RequestsState(rows.toList().toImmutableList(), PagedState(persistentListOf(), PagedPhase.Loaded), rows.count { !it.isApproved })

    private fun take(
        name: String,
        specs: List<ShotSpec> = standardShots,
        isOnline: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        val files =
            shoot(name, specs, theme = { spec, drawn -> OnvoTheme(spec.isDark, spec.language) { drawn() } }) {
                CompositionLocalProvider(LocalNavigator provides unused(), LocalIsOnline provides isOnline, content = content)
            }
        assertTrue(files.all { it.length() > 0 })
    }

    @Test
    fun everyKindOfRow() = take("notifications") { NotificationsScreen(state(), {}) }

    @Test
    fun cardsAboveTheRows() = take("notifications-cards") {
        NotificationsScreen(state { copy(push = PushPrompt.Ask, requests = requests(RequestRow(maya), RequestRow(sana, true))) }, {})
    }

    @Test
    fun manyRequestsAndNews() = take("notifications-many", listOf(ShotSpec(), ShotSpec(language = "ar", isDark = false))) {
        NotificationsScreen(
            state {
                copy(
                    hasUpdates = true,
                    requests = requests(RequestRow(maya), RequestRow(leo), RequestRow(sana), RequestRow(long)),
                )
            },
            {},
        )
    }

    @Test
    fun largeText() =
        take("notifications-large", listOf(ShotSpec(fontScale = 2f), ShotSpec(fontScale = 2f, language = "ar", isDark = false))) {
            NotificationsScreen(state { copy(requests = requests(RequestRow(maya))) }, {})
        }

    @Test
    fun aSmallPhone() = take("notifications-small", listOf(ShotSpec(width = 320, height = 640))) { NotificationsScreen(state(), {}) }

    @Test
    fun aTablet() = take(
        "notifications-tablet",
        listOf(ShotSpec(width = 1280, height = 800, density = 1.5f), ShotSpec(1280, 800, 1.5f, language = "ar")),
    ) {
        NotificationsScreen(state(), {})
    }

    @Test
    fun nothingYet() = take("notifications-empty") { NotificationsScreen(state(emptyList()), {}) }

    @Test
    fun loading() = take("notifications-loading", listOf(ShotSpec(), ShotSpec(isDark = false))) {
        NotificationsScreen(NotificationsState(viewer = Viewer.Member), {})
    }

    @Test
    fun offlineWithoutRows() = take("notifications-offline", isOnline = false) {
        val failed = NoticePage(list = PagedState(phase = PagedPhase.Failed(offline.error)))
        NotificationsScreen(NotificationsState(viewer = Viewer.Member, pages = persistentMapOf(NotificationFilter.All to failed)), {})
    }

    @Test
    fun offlineWithRows() = take("notifications-saved", listOf(ShotSpec()), isOnline = false) { NotificationsScreen(state(), {}) }

    @Test
    fun aGuest() = take("notifications-guest") { NotificationsScreen(NotificationsState(viewer = Viewer.Guest), {}) }

    @Test
    fun followRequests() = take("requests") {
        FollowRequestsScreen(
            FollowRequestsState(requests(RequestRow(maya), RequestRow(leo, true), RequestRow(sana), RequestRow(long))),
            {},
        )
    }

    @Test
    fun noFollowRequests() = take("requests-empty") { FollowRequestsScreen(FollowRequestsState(requests()), {}) }
}
