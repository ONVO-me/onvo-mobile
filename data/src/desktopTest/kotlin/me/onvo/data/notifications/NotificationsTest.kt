package me.onvo.data.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import me.onvo.core.result.getOrNull
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.social.FakeServer
import me.onvo.domain.notifications.AppNotification.Destination
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.AppNotification.Who
import me.onvo.domain.notifications.NotificationChange
import me.onvo.domain.notifications.NotificationFilter

class NotificationsTest {
    private fun read(json: String) = JsonRow(ApiJson.parseToJsonElement(json).jsonObject).notification()

    @Test
    fun readsEveryRecordedList() = runTest {
        val server = FakeServer(this)
        val notifications = NotificationsRepositoryImpl(server.api)
        val names =
            listOf(
                "list-isla",
                "filter-engaged",
                "filter-follows",
                "filter-games",
                "filter-likes",
                "filter-replies",
                "filter-updates",
                "list",
            )
        names.forEach { server.fixture("GET /notifications", "notifications/$it") }
        val rows = names.flatMap { checkNotNull(notifications.pages().load(null).getOrNull()).items }
        assertTrue(rows.isNotEmpty())
        assertTrue(rows.all { it.id.isNotEmpty() && it.createdAt.toEpochMilliseconds() > 0 })
        val view = rows.first { it.kind == Kind.StoryView }
        assertIs<Destination.Story>(view.destination)
        assertIs<Who.Many>(view.who)
    }

    @Test
    fun sendsTheFilter() = runTest {
        val server = FakeServer(this).fixture("GET /notifications", "notifications/filter-games")
        val notifications = NotificationsRepositoryImpl(server.api)
        notifications.pages(NotificationFilter.Games).load(null)
        notifications.pages().load("c")
        assertEquals("games", server.seen[0].query["filter"])
        assertEquals(mapOf("cursor" to "c", "limit" to "30"), server.seen[1].query)
    }

    @Test
    fun neverInventsPeopleOrPlaces() {
        val guest = read("""{"id":1,"type":"reply","payload":{"kind":"answer"},"destination":{"type":"post","post_id":4}}""")
        assertEquals(Kind.Answer, guest?.kind)
        assertEquals(Who.Guest, guest?.who)
        assertEquals(Destination.Post("4"), guest?.destination)
        assertEquals(Who.Someone, read("""{"id":1,"type":"like","actor_id":3,"actors":[]}""")?.who)
        // The post is gone, so its text must not be shown any more.
        val gone = read("""{"id":1,"type":"like","target_id":9,"destination":null,"payload":{"target_preview":"Secret"}}""")
        assertNull(gone?.destination)
        assertNull(gone?.preview)
        assertNull(read("""{"id":1,"type":"system","payload":{"kind":"new_thing"}}"""))
        assertNull(read("""{"id":1,"type":"poll"}"""))
        assertEquals(Destination.Post("9"), read("""{"id":1,"type":"like","target_id":9}""")?.destination)
    }

    @Test
    fun everyListHearsOfAChange() = runTest {
        val server = FakeServer(this)
        val notifications = NotificationsRepositoryImpl(server.api)
        val heard = mutableListOf<NotificationChange>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { notifications.changes.toList(heard) }
        server.on("POST /notifications/read-all", FakeServer.EMPTY).on("DELETE /notifications/5", FakeServer.error("internal_error"), 500)
        notifications.remove("5")
        notifications.readAll()
        runCurrent()
        assertEquals<List<NotificationChange>>(listOf(NotificationChange.AllRead), heard)
    }
}
