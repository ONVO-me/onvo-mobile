package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.auth.OAuthAttempt
import me.onvo.data.config.BackendConfig
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.ScheduleType
import me.onvo.platform.storage.LocalFileReader

/**
 * Port of the golden wire fixtures from `apps/ios/Tests/ThreadNavigationTests.swift` into
 * shared KMP `commonTest` (OAuthAttempt, private Profile follow_requested, Notifications,
 * DMs/SendDirectMessage, visibility, Catalog MediaReference, DeviceRow, DailySchedule,
 * recursive anonymous StoryComment, and Settings safety+inbox preferences).
 */
class IosThreadNavigationFixturesTest {
    private fun mockClient(
        handler: (route: String, body: JsonObject?) -> String,
    ): HttpClient = HttpClient(
        MockEngine { request ->
            val body =
                (request.body as? TextContent)?.text?.takeIf { it.isNotBlank() }?.let {
                    Json.parseToJsonElement(it).jsonObject
                }
            val dataJson = handler("${request.method.value} ${request.url.encodedPath}", body)
            respond(
                content = """{"data":$dataJson}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        },
    ) {
        expectSuccess = false
        install(ContentNegotiation) { json() }
        defaultRequest {
            url("https://api.test/v3/")
            contentType(ContentType.Application.Json)
        }
    }

    private fun <T> AppResult<T, *>.requireValue(): T = assertIs<AppResult.Success<T>>(this).value

    @Test
    fun oauthAttemptValidatesCallbackAndRejectsMalformedRedirects() {
        val attempt = OAuthAttempt(provider = "google")
        val callback = "${attempt.returnUrl}&ott=token"
        assertEquals("token", attempt.token(callback).requireValue())

        val invalidCallbacks =
            listOf(
                "${OAuthAttempt(provider = "google").returnUrl}&ott=token",
                callback.replace("/google/", "/twitter/"),
                "$callback&nonce=duplicate",
                "$callback&ott=duplicate",
                "${attempt.returnUrl}&error=denied",
                attempt.returnUrl,
                "https://oauth/google/callback?nonce=bad&ott=token",
                "onvo://user:pass@oauth/google/callback?nonce=bad&ott=token",
                "onvo://oauth:8080/google/callback?nonce=bad&ott=token",
            )
        for (invalid in invalidCallbacks) {
            assertIs<AppResult.Failure<AppError>>(attempt.token(invalid), "Expected failure for $invalid")
        }
    }

    @Test
    fun privateProfileFollowRequestedFixtureDecodesProperly() = runTest {
        val http =
            mockClient { route, _ ->
                when (route) {
                    "GET /v3/users/7" ->
                        """{"id":"7","username":"owner","is_private":true,"counts":{"followers":3},"viewer":{"follow_requested":true}}"""
                    "GET /v3/users/search" ->
                        """[{"id":"9","username":"pat","is_following":true},{"id":"7","username":"owner","follow_requested":true}]"""
                    else -> error("Unexpected route: $route")
                }
            }
        val users = UserRepositoryImpl(http, StaticBaseUrlProvider(BackendConfig("", "", "")), LocalFileReader())
        val profile = users.fetchUser(id = "7").requireValue()
        assertTrue(profile.isPrivate)
        assertTrue(profile.followRequested)
        assertFalse(profile.isFollowing)
        assertEquals("3", profile.followersCount)

        val searchResults = SearchRepositoryImpl(http).searchUsers("p").requireValue()
        assertTrue(searchResults[0].isFollowing)
        assertTrue(searchResults[1].followRequested)
        http.close()
    }

    @Test
    fun notificationFixturesMatchIosDestinationAndPreviewRules() = runTest {
        val http =
            mockClient { route, _ ->
                assertEquals("GET /v3/notifications", route)
                """
                {"items":[
                  {"id":"1","type":"follow","actors":[{"id":"7","name":"Two Words","username":"sam"}],
                   "destination":{"type":"profile","username":"sam"}},
                  {"id":"2","type":"follow","actor_id":"7","actors":[{"id":"7","name":"Two Words"}]},
                  {"id":"3","type":"reply","target_id":"333","payload":{"target_preview":"Hello"},
                   "destination":{"type":"post","post_id":"9","message_id":"22"}},
                  {"id":"4","type":"message","destination":{"type":"inbox","message_id":"37"}},
                  {"id":"5","type":"reply","target_id":"333","destination":null,
                   "payload":{"target_preview":"hidden"}}
                ],"has_more":false}
                """.trimIndent()
            }
        val items = NotificationsRepositoryImpl(http).fetch(PageCursor.FirstPage).requireValue().items
        assertEquals(NotificationDestination.Profile(username = "sam"), items[0].destination)
        assertEquals("Two Words", items[0].actorName)

        assertEquals(NotificationDestination.Profile(userId = "7"), items[1].destination)
        assertNull(items[1].actorUsername)

        assertEquals(NotificationDestination.Post(postId = "9", messageId = "22"), items[2].destination)
        assertEquals("Hello", items[2].body)

        assertEquals(NotificationDestination.Inbox(messageId = "37"), items[3].destination)

        assertNull(items[4].destination)
        assertEquals("", items[4].body)
        http.close()
    }

    @Test
    fun directMessageFixturesUseRecipientIdNeverRecipient() = runTest {
        var sentBody: JsonObject? = null
        val http =
            mockClient { route, body ->
                when (route) {
                    "GET /v3/dms" ->
                        """
                        {"items":[
                          {"peer":{"id":"2","username":"sam"},
                           "last_message":{"id":"11","body":"Hi","sender_id":"1"},"unread":2}
                        ],"has_more":false}
                        """.trimIndent()
                    "GET /v3/dms/2" ->
                        """{"items":[{"id":"11","sender_id":"1","recipient_id":"2","body":"Hi"}],"has_more":false}"""
                    "POST /v3/dms" -> {
                        sentBody = body
                        """{"id":"12"}"""
                    }
                    else -> error("Unexpected route: $route")
                }
            }
        val repo = MessagingRepositoryImpl(http)
        val conv = repo.conversations(PageCursor.FirstPage).requireValue().items.single()
        assertEquals(2, conv.unreadCount)
        assertEquals("1", conv.lastMessage.senderId)

        val dm = repo.fetchConversation("2", PageCursor.FirstPage).requireValue().items.single()
        assertEquals("1", dm.senderId)
        assertTrue(dm.isFromMe)

        assertEquals("12", repo.sendPrivateMessage("2", "Hi").requireValue())
        assertEquals(2L, sentBody?.get("recipient_id")?.jsonPrimitive?.long)
        assertNull(sentBody?.get("recipient"))
        http.close()
    }

    @Test
    fun visibilityArchivedCatalogDeviceScheduleStoryCommentAndSettingsFixtures() = runTest {
        val http =
            mockClient { route, _ ->
                when (route) {
                    "GET /v3/posts/9" ->
                        """
                        [{"id":"44","post_id":"9","body":"priv","is_root":true,
                          "visibility":"followers","author":{"id":"1","username":"me"}}]
                        """.trimIndent()
                    "GET /v3/posts/inbox" ->
                        """
                        {"items":[
                          {"id":"99","body":"old","is_archived":true,"is_seen":false,"created_at":"2026-01-01T00:00:00Z"}
                        ],"has_more":false}
                        """.trimIndent()
                    "GET /v3/media/spotify/search" ->
                        """[{"id":"7","title":"Test song","artist":"Sam"}]"""
                    "GET /v3/media/movies/search" ->
                        """[{"id":"8","title":"Test series","year":2024,"kind":"tv"}]"""
                    "GET /v3/devices" ->
                        """[{"id":"7","is_current":true,"platform":"ios","last_seen_at":"2026-01-01T00:00:00Z"}]"""
                    "GET /v3/settings/schedules" ->
                        """
                        [{"id":"31","type":"quiet_hours","starts_at":"22:30:00","ends_at":"06:15:00"},
                         {"id":"32","type":"auto_archive","starts_at":"01:00:00","ends_at":"02:00"}]
                        """.trimIndent()
                    "GET /v3/stories/1/comments" ->
                        """
                        [{"id":"1","author":{"id":"2","username":"sam"},"body":"hi","is_anonymous":false,
                          "likes":0,"liked":false,
                          "replies":[{"id":"2","author":{"id":"","username":"","display_name":"ONVO Guest"},
                            "body":"anon","is_anonymous":true,"likes":0,"liked":false}]}]
                        """.trimIndent()
                    "GET /v3/settings" ->
                        """
                        {"preferences":{
                          "safety":{"hide_likes":true,"allow_anon_stories":false},
                          "inbox":{"allow_only_registered":true,"allow_only_verified":true,"stop_all":true}
                        }}
                        """.trimIndent()
                    else -> error("Unexpected route: $route")
                }
            }
        val followersOnly = FeedRepositoryImpl(http).fetchPost("44", "9").requireValue()
        assertEquals(PostVisibility.Followers, followersOnly.visibility)
        assertTrue(followersOnly.isRoot)

        val archived = MessagingRepositoryImpl(http).fetchInbox(InboxTab.Inbox, PageCursor.FirstPage).requireValue().conversations.single()
        assertTrue(archived.isArchived)

        val catalog = MediaCatalogImpl(http)
        val song = catalog.search(CatalogKind.Song, "test").requireValue().single()
        val series = catalog.search(CatalogKind.Television, "series").requireValue().single()
        val songRef = buildJsonObject { putContent(song, null) }["media"]!!.jsonObject
        val seriesRef = buildJsonObject { putContent(series, null) }["media"]!!.jsonObject
        assertEquals("song", songRef["type"]!!.jsonPrimitive.content)
        assertEquals("7", songRef["id"]!!.jsonPrimitive.content)
        assertEquals("movie", seriesRef["type"]!!.jsonPrimitive.content)
        assertEquals("8", seriesRef["id"]!!.jsonPrimitive.content)
        assertEquals("tv", seriesRef["kind"]!!.jsonPrimitive.content)

        val controls = AccountControlsImpl(http)
        val session = controls.devices().requireValue().single()
        assertTrue(session.current)
        assertEquals("ios", session.platform)

        val quiet = controls.schedules(ScheduleType.Quiet).requireValue().single()
        assertEquals("22:30", quiet.start)
        assertEquals("06:15", quiet.end)
        val archive = controls.schedules(ScheduleType.Archive).requireValue().single()
        assertEquals("32", archive.id)

        val comment = StoryDiscussionImpl(http).comments("1").requireValue().single()
        assertEquals("sam", comment.author?.username)
        assertNull(comment.replies.single().author)

        val noOpHasher =
            object : PasswordHasher {
                override fun hash(plaintext: String): String = plaintext
            }
        val settingsRepo = SettingsRepositoryImpl(http, noOpHasher)
        val safety = settingsRepo.fetchSafety().requireValue()
        val inbox = settingsRepo.fetchInboxPrefs().requireValue()
        assertTrue(safety.allowOnlyVerified)
        assertTrue(safety.allowOnlyRegistered)
        assertTrue(safety.hideLikes)
        assertFalse(safety.allowAnonStories)
        assertTrue(inbox.stopAll)
        http.close()
    }
}
