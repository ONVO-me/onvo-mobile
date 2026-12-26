package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.url
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.media.UploadedMedia

class NestedReplyContractTest {
    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        HttpClient(MockEngine(handler)) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest { url("https://api.test/v3/"); contentType(ContentType.Application.Json) }
        }

    private val question = """{"id":"1100","post_id":"800","parent_message_id":null,"body":"Question","is_anonymous":true,"author":{"id":"0","username":"guest"}}"""
    private val root = """{"id":"1200","post_id":"800","parent_message_id":"1100","body":"Answer","counts":{"views":0,"replies":4},"question":$question} """.trim()
    private val comment = """{"id":"1300","post_id":"800","parent_message_id":"1200","body":"First comment","counts":{"replies":1}}"""
    private val nested = """{"id":"1400","post_id":"800","parent_message_id":"1300","body":"Nested drawing","is_anonymous":true,"author":{"id":"0","username":"guest"},"media_type":"draw","media_url":"https://cdn.test/drawing.png"}"""
    private val deeper = """{"id":"1500","post_id":"800","parent_message_id":"1400","body":"Third level"}"""
    private val orphan = """{"id":"1600","post_id":"800","parent_message_id":null,"body":"Surviving orphan"}"""
    // Deliberately unordered: linkage comes from parent IDs, never from array position.
    private val thread = """{"data":[$deeper,$question,$nested,$root,$orphan,$comment]}"""

    @Test
    fun focused_reply_does_not_consume_the_page_cursor_or_promote_a_sibling() = runTest {
        val requests = mutableListOf<String>()
        val http = client { request ->
            assertEquals("/v3/posts/800", request.url.encodedPath)
            val query = request.url.parameters
            val payload = when {
                query["focus_id"] != null -> {
                    assertEquals("16", query["limit"])
                    assertEquals("1500", query["focus_id"])
                    assertNull(query["cursor"])
                    requests += "focus"
                    """{"data":[$root,$comment,$nested,$deeper],"meta":{"has_more":false}}"""
                }
                query["cursor"] != null -> {
                    assertEquals("30", query["limit"])
                    assertEquals("page-two", query["cursor"])
                    requests += "more"
                    """{"data":[$nested,$deeper,$orphan],"meta":{"has_more":false}}"""
                }
                else -> {
                    assertEquals("30", query["limit"])
                    requests += "first"
                    """{"data":[$question,$root,$comment],"meta":{"cursor":"page-two","has_more":true}}"""
                }
            }
            respond(payload, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val repository = FeedRepositoryImpl(http)
        val first = assertIs<AppResult.Success<PostThread>>(repository.fetchThread("1500", "800")).value
        assertEquals("1200", first.root.id)
        assertEquals(listOf("1300","1400","1500"), first.replies.map { it.id })
        val cursor = assertIs<PageCursor.IdRange>(first.nextReplyCursor)
        val next = assertIs<AppResult.Success<PagedResult<Post>>>(repository.fetchMoreReplies("800", cursor)).value
        assertEquals(listOf("1400","1500","1600"), next.items.map { it.id })
        assertNull(next.nextCursor)
        assertEquals(listOf("first","focus","more"), requests)
    }

    @Test
    fun thread_keeps_canonical_root_and_every_exact_parent_including_anonymous_and_orphan_nodes() = runTest {
        val http = client { request ->
            assertEquals("/v3/posts/800", request.url.encodedPath)
            respond(thread, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val saved = assertIs<AppResult.Success<PostThread>>(FeedRepositoryImpl(http).fetchThread("1400", "800")).value

        assertEquals("1200", saved.root.id)
        assertEquals("800", saved.root.threadId)
        assertEquals("1100", saved.root.replyToId)
        assertEquals("1100", saved.root.question?.id)
        assertEquals(mapOf("1300" to "1200", "1400" to "1300", "1500" to "1400", "1600" to null), saved.replies.associate { it.id to it.replyToId })
        assertTrue(saved.replies.all { it.threadId == "800" && !it.isRoot })
        val anonymous = saved.replies.single { it.id == "1400" }
        assertTrue(anonymous.isAnonymous)
        assertIs<PostContent.Drawing>(anonymous.content)
        http.close()
    }

    @Test
    fun single_message_hydration_returns_selected_comment_instead_of_the_post_root() = runTest {
        val http = client { respond(thread, headers = headersOf(HttpHeaders.ContentType, "application/json")) }
        val repository = FeedRepositoryImpl(http)

        val selected = assertIs<AppResult.Success<Post>>(repository.fetchPost("1400", "800")).value
        assertEquals("1400", selected.id)
        assertEquals("1300", selected.replyToId)
        assertEquals("800", selected.threadId)
        assertTrue(selected.isAnonymous)
        assertFalse(selected.isRoot)
        assertEquals("1200", assertIs<AppResult.Success<Post>>(repository.fetchPost("1200", "800")).value.id)
        assertIs<AppResult.Failure<*>>(repository.fetchPost("9999", "800"), "a missing selected comment must not silently become the root")
        assertEquals("1200", assertIs<AppResult.Success<Post>>(repository.fetchPost("800")).value.id, "post-container-only navigation remains supported")
        http.close()
    }

    @Test
    fun posting_nested_reply_uses_message_parent_not_post_container_and_reloaded_parent_matches() = runTest {
        var writes = 0
        val http = client { request ->
            if (request.method.value == "POST") {
                writes++
                assertEquals("/v3/posts/800/replies", request.url.encodedPath)
                val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
                assertEquals("1300", body["parent_message_id"]?.jsonPrimitive?.content)
                assertEquals("true", body["is_anonymous"]?.jsonPrimitive?.content)
                assertEquals("saved-drawing", body["media_upload_id"]?.jsonPrimitive?.content)
                respond("""{"data":$nested}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
            } else respond(thread, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val saved = assertIs<AppResult.Success<Post>>(MessagingRepositoryImpl(http).createComment(
            "800", "1300", PostContent.Text("Nested drawing"), true,
            UploadedMedia("draw", "https://cdn.test/drawing.png", "saved-drawing"),
        )).value
        assertEquals("1400", saved.id)
        assertEquals("1300", saved.replyToId)
        assertEquals("800", saved.threadId)
        assertFalse(saved.isRoot)
        val reloaded = assertIs<AppResult.Success<Post>>(FeedRepositoryImpl(http).fetchPost(saved.id, saved.threadId)).value
        assertEquals(saved.replyToId, reloaded.replyToId)
        assertEquals(saved.isAnonymous, reloaded.isAnonymous)
        assertEquals(1, writes)
        http.close()
    }

    @Test
    fun default_top_level_parent_is_omitted_then_taken_from_confirmed_message() = runTest {
        val http = client { request ->
            val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
            assertNull(body["parent_message_id"])
            respond("""{"data":$comment}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val saved = assertIs<AppResult.Success<Post>>(MessagingRepositoryImpl(http).createComment("800", null, PostContent.Text("First comment"))).value
        assertEquals("1200", saved.replyToId)
        assertEquals("800", saved.threadId)
        http.close()
    }

    @Test
    fun invalid_selected_parent_is_rejected_instead_of_becoming_a_top_level_reply() = runTest {
        var calls = 0
        val http = client { calls++; respond("{}", headers = headersOf(HttpHeaders.ContentType, "application/json")) }
        val repository = MessagingRepositoryImpl(http)
        for (parent in listOf("", "not-a-message", "0", "-1")) {
            assertIs<AppResult.Failure<*>>(repository.createComment("800", parent, PostContent.Text("reply")))
        }
        assertEquals(0, calls)
        http.close()
    }
}
