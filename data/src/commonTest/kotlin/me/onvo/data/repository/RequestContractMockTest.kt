package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.result.AppResult
import me.onvo.data.auth.NoOpPasswordHasher
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.InboxTab

/**
 * MockEngine request-shape regression tests (no live backend).
 *
 * Every case asserts the **onvo-new-api (`/v3`)** contract the migrated repos speak: the feed cases
 * cover cursor-paginated `{ data:{ items, next_cursor, has_more } }` MessageDto pages, the
 * `users/{id}/posts` route, MessageDto media mapping (music/draw), counts/viewer seeding, and the
 * `{ message_id }` like/bookmark/repost bodies; the settings case covers updating a single switch in a
 * preferences section via `POST /v3/settings/preferences`; the inbox case covers `GET /v3/posts/inbox`
 * + opaque-cursor load-more.
 */
class RequestContractMockTest {
    private class Captured {
        var path: String = ""
        var query: String = ""
        var body: String = ""
    }

    private fun client(
        cap: Captured,
        responseJson: String,
    ): HttpClient {
        val engine =
            MockEngine { request ->
                cap.path = request.url.encodedPath
                cap.query = request.url.encodedQuery
                cap.body = (request.body as? TextContent)?.text.orEmpty()
                respond(content = responseJson, headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
        return HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest {
                url("http://test.local/")
                contentType(ContentType.Application.Json)
            }
        }
    }

    @Test
    fun settings_toggle_updates_only_the_selected_switch() = runTest {
        val cap = Captured()
        val repo = SettingsRepositoryImpl(client(cap, """{"data":{"ok":true}}"""), NoOpPasswordHasher())
        repo.update("safety", "profanity_filter", true)

        assertTrue(cap.path.endsWith("settings/preferences"), "write hits settings/preferences, path was ${cap.path}")
        val obj = Json.parseToJsonElement(cap.body).jsonObject
        assertEquals("safety", obj["section"]!!.jsonPrimitive.content)
        val value = obj["value"]!!.jsonObject
        assertEquals(true, value["profanity_filter"]!!.jsonPrimitive.booleanOrNull, "the toggled key is set to true")
        assertFalse(value["profanity_filter"]!!.jsonPrimitive.isString, "value must be a JSON boolean, not \"true\"")
        assertEquals(setOf("profanity_filter"), value.keys)
        repo.update("safety", "allow_only_verified", true)
        val gate = Json.parseToJsonElement(cap.body).jsonObject
        assertEquals("inbox", gate["section"]!!.jsonPrimitive.content)
        assertEquals(setOf("allow_only_verified"), gate["value"]!!.jsonObject.keys)
    }

    @Test
    fun fetch_user_posts_hits_users_id_posts() = runTest {
        val cap = Captured()
        val repo = FeedRepositoryImpl(client(cap, """{"data":{"items":[]}}"""))

        repo.fetchUserPosts("42", PageCursor.FirstPage)

        assertTrue(cap.path.endsWith("users/42/posts"), "expected users/42/posts, got ${cap.path}")
        assertFalse(cap.query.contains("user="), "must not send a ?user= param")
    }

    @Test
    fun timeline_hits_feed_home_and_pages_by_opaque_cursor() = runTest {
        val cap = Captured()
        val body =
            """
            {"data":{"items":[
              {"id":"11","post_id":"5","body":"a","author":{"id":"7","username":"u7","display_name":"Seven","is_verified":true},
               "counts":{"likes":3,"reposts":1,"replies":2,"bookmarks":4},"viewer":{"liked":true,"bookmarked":false,"reposted":false},
               "created_at":"2026-06-18T10:00:00Z"}
            ],"next_cursor":"CURSOR_ABC","has_more":true}}
            """.trimIndent()
        val repo = FeedRepositoryImpl(client(cap, body))

        val page = (repo.fetchTimeline(PageCursor.FirstPage) as AppResult.Success).value
        assertTrue(cap.path.endsWith("feed/home"), "home feed must hit feed/home, got ${cap.path}")
        assertFalse(cap.query.contains("cursor="), "first page must NOT send a cursor")

        val post = page.items.first()
        assertEquals("11", post.id, "Post.id is the MESSAGE id")
        assertEquals("5", post.threadId, "Post.threadId is the POST id (post_id)")
        assertEquals("Seven", post.authorFullname)
        assertTrue(post.authorIsVerified)
        assertEquals(3, post.engagement.likeCount)
        assertEquals(4, post.engagement.bookmarkCount, "v3 surfaces a real bookmark count")
        assertTrue(post.viewerActions.liked, "viewer.liked seeds the cached like state")
        assertTrue(page.hasMore)

        // Load-more carries the opaque next_cursor back as ?cursor=.
        repo.fetchTimeline(page.nextCursor!!)
        assertTrue(cap.query.contains("cursor=CURSOR_ABC"), "load-more must send the opaque cursor, got ${cap.query}")
    }

    @Test
    fun like_bookmark_repost_send_message_id_body() = runTest {
        val cap = Captured()
        val repo = FeedRepositoryImpl(client(cap, """{"data":{"liked":true}}"""))

        repo.like("99")
        assertTrue(cap.path.endsWith("likes"), "like hits /likes, got ${cap.path}")
        assertEquals(99L, messageIdOf(cap.body))

        repo.bookmark("99")
        assertTrue(cap.path.endsWith("bookmarks"), "bookmark hits /bookmarks, got ${cap.path}")

        repo.repost("99")
        assertTrue(cap.path.endsWith("messages/repost"), "repost hits /messages/repost, got ${cap.path}")
        assertEquals(99L, messageIdOf(cap.body), "repost targets the MESSAGE id")
    }

    /** Reads the numeric `message_id` from a captured like/bookmark/repost request body. */
    private fun messageIdOf(body: String): Long {
        val obj = Json.parseToJsonElement(body).jsonObject
        return obj["message_id"]!!.jsonPrimitive.content.toLong()
    }

    @Test
    fun draw_media_type_parses_into_drawing_content() = runTest {
        val cap = Captured()
        // v3 MessageDto: media_type + media blob {"type":"draw","data":"<url>"}.
        val body =
            """
            {"data":{"items":[
              {"id":"11","body":null,"media_type":"draw","media":{"type":"draw","data":"https://cdn.onvo.me/d.png"},
               "author":{"id":"7","username":"dunhill"},"counts":{"likes":0,"reposts":0,"replies":0,"bookmarks":0},
               "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"2026-06-18T10:00:00Z"}
            ]}}
            """.trimIndent()
        val repo = FeedRepositoryImpl(client(cap, body))

        val result = repo.fetchCategoryFeed(PostCategory.Arts, PageCursor.FirstPage)
        assertTrue(cap.path.endsWith("posts/category/arts_design"), "expected the arts category, got ${cap.path}")
        val post = (result as AppResult.Success).value.items.first()
        val drawing = post.content as PostContent.Drawing
        assertEquals("https://cdn.onvo.me/d.png", drawing.imageUrl, "draw post must render its image, not a blank Text")
    }

    @Test
    fun music_media_type_parses_into_music_content() = runTest {
        val cap = Captured()
        val body =
            """
            {"data":{"items":[
              {"id":"11","body":null,"media_type":"music",
               "media":{"id":"abc","nm":"Song Title","art":"The Artist","bimg":"https://img/cover.jpg"},
               "author":{"id":"7","username":"dj"},"counts":{"likes":0,"reposts":0,"replies":0,"bookmarks":0},
               "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"2026-06-18T10:00:00Z"}
            ]}}
            """.trimIndent()
        val repo = FeedRepositoryImpl(client(cap, body))

        val result = repo.fetchCategoryFeed(PostCategory.Entertainment, PageCursor.FirstPage)
        assertTrue(cap.path.endsWith("posts/category/entertainment"), "expected the entertainment category, got ${cap.path}")
        val post = (result as AppResult.Success).value.items.first()
        val music = post.content as PostContent.Music
        assertEquals("Song Title", music.track.title)
        assertEquals("The Artist", music.track.artist)
        assertEquals("https://img/cover.jpg", music.track.artworkUrl)
    }

    @Test
    fun thread_fetch_maps_root_and_replies() = runTest {
        val cap = Captured()
        // GET /v3/posts/:id → { data: MessageDto[] } ordered [root, reply, …].
        val body =
            """
            {"data":[
              {"id":"11","post_id":"5","body":"root","author":{"id":"5","username":"me"},
               "counts":{"likes":0,"reposts":0,"replies":1,"bookmarks":0,"views":0},
               "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"2026-06-18T10:00:00Z"},
              {"id":"12","post_id":"5","parent_message_id":"11","body":"reply","author":{"id":"9","username":"u9"},
               "counts":{"likes":0,"reposts":0,"replies":0,"bookmarks":0},
               "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"2026-06-18T10:01:00Z"}
            ]}
            """.trimIndent()
        val repo = FeedRepositoryImpl(client(cap, body))

        val thread = (repo.fetchThread("5") as AppResult.Success).value
        assertTrue(cap.path.endsWith("posts/5"), "thread hits posts/5, got ${cap.path}")
        assertEquals("11", thread.root.id, "first row is the thread root")
        assertEquals(1, thread.replies.size, "subsequent rows are replies")
        assertEquals("12", thread.replies.first().id)
    }

    @Test
    fun inbox_hits_posts_inbox_and_pages_by_opaque_cursor() = runTest {
        val cap = Captured()
        // v3 inbox page: { data:{ items, next_cursor, has_more } }.
        val body =
            """
            {"data":{"items":[
              {"id":"123","body":"hi","is_anonymous":false,"is_seen":false,"created_at":"2026-06-18T10:00:00Z",
               "author":{"id":"42818","username":"alice","display_name":"Alice","avatar_url":null,"is_verified":false}}
            ],"next_cursor":"CURSOR_OLD","has_more":true}}
            """.trimIndent()
        val repo = MessagingRepositoryImpl(client(cap, body))

        val page1 = (repo.fetchInbox(InboxTab.Inbox, PageCursor.FirstPage) as AppResult.Success).value
        assertTrue(cap.path.endsWith("posts/inbox"), "inbox hits posts/inbox, got ${cap.path}")
        assertFalse(cap.query.contains("cursor="), "first page must NOT send a cursor")
        assertTrue(page1.hasMore, "has_more=true => more")
        val cursor = page1.nextCursor as PageCursor.IdRange
        assertEquals("CURSOR_OLD", cursor.lastId, "next cursor carries the opaque next_cursor string")

        // Load-more must send the opaque ?cursor=.
        repo.fetchInbox(InboxTab.Inbox, cursor)
        assertTrue(cap.query.contains("cursor=CURSOR_OLD"), "load-more must send ?cursor=<opaque>, got ${cap.query}")
        assertFalse(cap.query.contains("offset="), "v3 inbox is cursor-only (no offset)")
    }
}
