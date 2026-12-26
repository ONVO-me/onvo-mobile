package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.feature.notifications.NotificationKind

class NotificationsParseTest {
    private fun client(body: String) = HttpClient(MockEngine {
        respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }) { defaultRequest { url("https://test.local/") } }

    @Test fun filtersAreSentToTheApiWithThePageCursor() = runTest {
        val http = HttpClient(MockEngine { request ->
            assertEquals("replies", request.url.parameters["filter"])
            assertEquals("cursor-token", request.url.parameters["cursor"])
            respond("""{"data":{"items":[]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }) { defaultRequest { url("https://test.local/") } }
        assertIs<AppResult.Success<*>>(NotificationsRepositoryImpl(http).fetch(
            PageCursor.IdRange(lastId = "cursor-token"), me.onvo.domain.repository.NotificationFilter.Replies))
        http.close()
    }

    @Test fun rendersAllEventKindsWithRealUsernameAndGroupedActivity() = runTest {
        val kinds = listOf("follow", "like", "reply", "repost", "bookmark", "story_like", "story_view", "message", "story_comment")
        val items = kinds.mapIndexed { i, kind -> """{"id":"$i","type":"$kind","state":"seen","actors":[{"id":"7","name":"A display name","username":"real_handle"}],"actor_count":8,"created_at":"2026-01-01T01:00:00Z","updated_at":"2026-01-02T01:00:00Z","destination":null}""" }
        val repo = NotificationsRepositoryImpl(client("""{"data":{"items":[${items.joinToString(",")}],"next_cursor":"next","has_more":true}}"""))
        val page = (repo.fetch(PageCursor.FirstPage) as AppResult.Success).value
        assertEquals(9, page.items.map { it.kind }.distinct().size)
        assertEquals(NotificationKind.Bookmark, page.items[4].kind)
        assertTrue(page.items.all { !it.isRead && it.destination == null })
        assertEquals("real_handle", page.items.first().actorUsername)
        assertEquals("A display name", page.items.first().actorName)
        assertEquals(8, page.items.first().actorCount)
        assertEquals("2026-01-02T01:00:00Z", page.items.first().updatedAt.toString())
        assertTrue(page.hasMore)
        assertEquals(PageCursor.IdRange(lastId = "next"), page.nextCursor)
    }

    @Test fun explicitDestinationsPreserveRootAndReplyAndNeverUseTargetGuessing() = runTest {
        val nodes = listOf(
            """{"type":"post","post_id":"10","message_id":"11"}""",
            """{"type":"profile","username":"real_name"}""",
            """{"type":"story","story_id":"12"}""",
            """{"type":"inbox","message_id":"13"}""",
            "null", """{"type":"inbox","message_id":null}""", """{"type":"future","post_id":"10"}"""
        )
        val items = nodes.mapIndexed { i, destination -> """{"id":"$i","type":"reply","target_id":"WRONG","actors":[{"name":"Not a username"}],"payload":{"target_preview":"The reply"},"destination":$destination}""" }
        val page = (NotificationsRepositoryImpl(client("""{"data":{"items":[${items.joinToString(",")}]}}""")).fetch(PageCursor.FirstPage) as AppResult.Success).value
        assertEquals(listOf(NotificationDestination.Post("10", "11"), NotificationDestination.Profile(username = "real_name"),
            NotificationDestination.Story("12"), NotificationDestination.Inbox("13"), null, null, null), page.items.map { it.destination })
        assertTrue(page.items.all { it.actorUsername == null })
        assertEquals("The reply", page.items.first().body)
        assertTrue(page.items.filter { it.destination == null }.all { it.body.isEmpty() })
    }

    @Test fun legacyFallbackIsConservativeAndExplicitNullIsAuthoritative() = runTest {
        val page = (NotificationsRepositoryImpl(client("""{"data":{"items":[
          {"id":"1","type":"follow","actor_id":"7","actors":[{"name":"Display Name"}]},
          {"id":"2","type":"follow","actor_id":"7","destination":null},
          {"id":"3","type":"reply","target_id":"123"},
          {"id":"4","type":"message","target_id":"123"},
          {"id":"5","type":"story_view","target_id":"456"}
        ]}}""")).fetch(PageCursor.FirstPage) as AppResult.Success).value
        assertEquals(listOf(NotificationDestination.Profile(userId = "7"), null, null, null, NotificationDestination.Story("456")), page.items.map { it.destination })
    }

    @Test fun missingPageOrReadAcknowledgementIsNotSuccess() = runTest {
        assertIs<AppResult.Failure<*>>(NotificationsRepositoryImpl(client("{}")).fetch(PageCursor.FirstPage))
        assertIs<AppResult.Failure<*>>(NotificationsRepositoryImpl(client("{}")).markRead("1"))
        assertIs<AppResult.Failure<*>>(NotificationsRepositoryImpl(client("""{"data":{"read":false}}""")).markRead("1"))
        assertIs<AppResult.Success<*>>(NotificationsRepositoryImpl(client("""{"data":{"read":true}}""")).markRead("1"))
    }
}
