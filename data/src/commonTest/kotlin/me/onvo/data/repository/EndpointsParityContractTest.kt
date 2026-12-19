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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.auth.AuthRepositoryImpl
import me.onvo.data.config.BackendConfig
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.feature.notifications.NotificationKind
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.DmMediaAttachment
import me.onvo.domain.repository.FeedEvent
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.storage.LocalFileReader
import me.onvo.platform.storage.SecureStorage

class EndpointsParityContractTest {
    private fun mockClient(
        handler: (route: String, query: Map<String, String>, body: JsonObject?) -> Pair<HttpStatusCode, String>,
    ): HttpClient = HttpClient(
        MockEngine { request ->
            val body = (request.body as? TextContent)?.text?.takeIf { it.isNotBlank() }?.let {
                Json.parseToJsonElement(it).jsonObject
            }
            val query = request.url.parameters.names().associateWith { request.url.parameters[it].orEmpty() }
            val (status, jsonText) = handler("${request.method.value} ${request.url.encodedPath}", query, body)
            respond(
                content = jsonText,
                status = status,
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
    fun statusRepositoryRefreshesUpdatesBadgesAcksModalsAndClearsOnLogout() = runTest {
        val calls = mutableListOf<String>()
        val http = mockClient { route, _, _ ->
            calls += route
            when (route) {
                "GET /v3/auth/status" -> HttpStatusCode.OK to """
                    {"data":{
                      "user":{
                        "id":"9","username":"@sara","display_name":"Sara",
                        "is_verified":true,"email_verified":false,"plus_active":true
                      },
                      "counts":{
                        "unread_notifications":3,"pending_follow_requests":2,
                        "unread_messages":4,"pending_inbox":5,"archived":1,"sent":2
                      },
                      "vuse":"v_123",
                      "guest_avatar_url":"https://cdn.test/guest.png",
                      "web_modal":{
                        "id":"wm1","url":"https://onvo.me/promo","title":"Promo",
                        "show_header":true,"manual_close":false,"show_close_after":3
                      },
                      "dialog":{
                        "id":"d1","title":"Update","body":"New version",
                        "button_label":"Open","button_url":"https://onvo.me","dismissible":true
                      }
                    }}
                """.trimIndent()
                "POST /v3/webviews/wm1/seen",
                "POST /v3/dialogs/d1/seen",
                "POST /v3/auth/verify/request",
                -> HttpStatusCode.OK to """{"data":{"ok":true}}"""
                else -> error("Unexpected route: $route")
            }
        }
        val repo = StatusRepositoryImpl(http)
        val status = repo.refresh().requireValue()
        assertEquals("sara", status.user.username)
        assertTrue(status.user.plusActive)
        assertEquals(5, status.counts.notificationBadge)
        assertEquals(5, status.counts.inboxBadge)
        assertEquals("https://cdn.test/guest.png", status.guestAvatarUrl)
        assertEquals("wm1", status.webModal?.id)
        assertEquals("d1", status.dialog?.id)

        repo.markNotificationsSeen()
        assertEquals(2, repo.status.value?.counts?.notificationBadge)

        repo.markInboxAnswered()
        assertEquals(4, repo.status.value?.counts?.pendingInbox)
        // Decoupled from DM unread count (iOS bug #9).
        assertEquals(4, repo.status.value?.counts?.unreadMessages)

        repo.updateRequestCount(0)
        assertEquals(0, repo.status.value?.counts?.notificationBadge)

        repo.markWebviewSeen("wm1").requireValue()
        assertNull(repo.status.value?.webModal)

        repo.markDialogSeen("d1").requireValue()
        assertNull(repo.status.value?.dialog)

        repo.resendVerificationEmail().requireValue()
        assertTrue("POST /v3/auth/verify/request" in calls)

        repo.clearSession()
        assertNull(repo.status.value)
        http.close()
    }

    @Test
    fun subscriptionsRepositoryCoversMePortalAndAppleJws() = runTest {
        var sentJws: String? = null
        val http = mockClient { route, _, body ->
            when (route) {
                "GET /v3/subscriptions/me" -> HttpStatusCode.OK to """
                    {"data":{
                      "plus_active":true,"apple_available":true,"plan":"plus_annual",
                      "state":"active","provider":"apple","current_period_end":"2027-01-01T00:00:00Z"
                    }}
                """.trimIndent()
                "POST /v3/subscriptions/portal" -> HttpStatusCode.OK to """{"data":{"url":"https://billing.stripe.test/session"}}"""
                "POST /v3/subscriptions/apple" -> {
                    sentJws = body?.get("signed_transaction")?.jsonPrimitive?.content
                    HttpStatusCode.OK to """
                        {"data":{
                          "plus_active":true,"apple_available":true,
                          "plan":"plus_annual","state":"active","provider":"apple"
                        }}
                    """.trimIndent()
                }
                else -> error("Unexpected route: $route")
            }
        }
        val repo = SubscriptionsRepositoryImpl(http)
        val status = repo.me().requireValue()
        assertTrue(status.plusActive)
        assertTrue(status.appleAvailable)
        assertEquals("plus_annual", status.plan)
        assertEquals("https://billing.stripe.test/session", repo.portal().requireValue())
        assertTrue(repo.linkAppleTransaction("eyJhbGciOiJFUzI1NiJ9.payload.sig").requireValue().plusActive)
        assertEquals("eyJhbGciOiJFUzI1NiJ9.payload.sig", sentJws)
        assertIs<AppResult.Failure<AppError>>(repo.linkAppleTransaction("   "))
        http.close()
    }

    @Test
    fun directMessagesSupportsMediaFieldsUnreadCountAndPeerVerified() = runTest {
        var lastSendBody: JsonObject? = null
        val http = mockClient { route, _, body ->
            when (route) {
                "POST /v3/dms" -> {
                    lastSendBody = body
                    HttpStatusCode.OK to """{"data":{"id":"404"}}"""
                }
                "GET /v3/dms/unread/count" -> HttpStatusCode.OK to """{"data":{"unread":7}}"""
                "GET /v3/dms" -> HttpStatusCode.OK to """
                    {"data":{"items":[{"unread":2,"peer":{"id":"12","username":"ali","display_name":"Ali","is_verified":true},
                      "last_message":{"id":"88","sender_id":"12","recipient_id":"1","body":"hi","created_at":"2026-01-01T00:00:00Z"}}],
                      "next_cursor":null,"has_more":false}}
                """.trimIndent()
                else -> error("Unexpected route: $route")
            }
        }
        val repo = MessagingRepositoryImpl(http)
        assertEquals(7, repo.unreadCount().requireValue())

        val conv = repo.conversations(PageCursor.FirstPage).requireValue().items.single()
        assertTrue(conv.peerIsVerified)

        val mediaId = repo.sendPrivateMessage(
            peerId = "12",
            text = null,
            media = DmMediaAttachment(
                mediaType = "image",
                mediaUrl = "https://cdn.onvo.me/pic.jpg",
                mediaJson = """{"type":"image","url":"https://cdn.onvo.me/pic.jpg"}""",
            ),
        ).requireValue()
        assertEquals("404", mediaId)
        assertEquals(12L, lastSendBody?.get("recipient_id")?.jsonPrimitive?.long)
        assertNull(lastSendBody?.get("body"))
        assertEquals("image", lastSendBody?.get("media_type")?.jsonPrimitive?.content)
        assertEquals("https://cdn.onvo.me/pic.jpg", lastSendBody?.get("media_url")?.jsonPrimitive?.content)
        assertEquals("image", lastSendBody?.get("media")?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertIs<AppResult.Failure<AppError>>(repo.sendPrivateMessage("12", "   ", null))
        http.close()
    }

    @Test
    fun feedExploreSeenEventsEditCatalogAndSenderHint() = runTest {
        var seenBody: JsonObject? = null
        var eventsBody: JsonObject? = null
        var editBody: JsonObject? = null
        var createBody: JsonObject? = null
        val http = mockClient { route, _, body ->
            when (route) {
                "GET /v3/posts" -> HttpStatusCode.OK to """
                    {"data":{"items":[{"id":"10","post_id":"10","body":"hi","is_root":true,"is_anonymous":true,
                      "sender_hint":{"state":"revealed","id":"g1","country":"SA","device":"iOS"},
                      "author":{"id":"1","username":"u1"}}],"next_cursor":"c2","has_more":true}}
                """.trimIndent()
                "POST /v3/feed/seen" -> {
                    seenBody = body
                    HttpStatusCode.OK to """{"data":{"marked":2}}"""
                }
                "POST /v3/feed/events" -> {
                    eventsBody = body
                    HttpStatusCode.OK to """{"data":{"recorded":2}}"""
                }
                "PATCH /v3/messages/10" -> {
                    editBody = body
                    HttpStatusCode.OK to """{"data":{"id":"10"}}"""
                }
                "POST /v3/posts" -> {
                    createBody = body
                    HttpStatusCode.OK to """{"data":{"post_id":"55","message_id":"56"}}"""
                }
                "GET /v3/posts/55" -> HttpStatusCode.OK to """
                    {"data":[{"id":"56","post_id":"55","body":"watch","is_root":true,"author":{"id":"1","username":"me"}}]}
                """.trimIndent()
                else -> error("Unexpected route: $route")
            }
        }
        val repo = FeedRepositoryImpl(http)
        val explore = repo.fetchExplore(PageCursor.FirstPage).requireValue()
        val firstPost = explore.items.single()
        assertEquals("10", firstPost.id)
        assertEquals(InboxSenderHint.Revealed(id = "g1", country = "SA", device = "iOS"), firstPost.senderHint)

        repo.markSeen(listOf("10", "11", "10")).requireValue()
        assertEquals(listOf(10L, 11L), seenBody?.get("ids")?.jsonArray?.map { it.jsonPrimitive.long })

        repo.recordFeedEvents(
            listOf(FeedEvent("10", "impression"), FeedEvent("10", "dwell", dwellMs = 2400L)),
        ).requireValue()
        assertEquals(2400L, eventsBody?.get("events")?.jsonArray?.get(1)?.jsonObject?.get("dwell_ms")?.jsonPrimitive?.long)

        val edited = repo.editMessage("10", "updated body").requireValue()
        assertEquals("10", edited.id)
        assertEquals("updated body", editBody?.get("body")?.jsonPrimitive?.content)

        val tvCatalog = CatalogItem(id = "99", title = "Show", subtitle = "2025", kind = CatalogKind.Television)
        repo.createPost(
            content = PostContent.Text("watch"),
            visibility = PostVisibility.Public,
            attachment = null,
            category = null,
            catalog = tvCatalog,
        ).requireValue()
        val mediaRef = createBody?.get("media")?.jsonObject
        assertEquals("movie", mediaRef?.get("type")?.jsonPrimitive?.content)
        assertEquals("tv", mediaRef?.get("kind")?.jsonPrimitive?.content)
        assertEquals("99", mediaRef?.get("id")?.jsonPrimitive?.content)
        http.close()
    }

    @Test
    fun sendQuestionOmitsUploadIdWhenAnonymousAndIncludesWhenNamed() = runTest {
        val bodies = mutableListOf<JsonObject>()
        val http = mockClient { route, _, body ->
            when (route) {
                "POST /v3/messages" -> {
                    bodies += body!!
                    HttpStatusCode.OK to """{"data":{"id":"1"}}"""
                }
                else -> error("Unexpected route: $route")
            }
        }
        val repo = MessagingRepositoryImpl(http)
        val media = UploadedMedia(mediaUrl = "https://cdn.onvo.me/x.jpg", mediaType = "image", mediaUploadId = "up_1")
        repo.sendQuestion("7", PostContent.Text("anon"), anonymous = true, attachment = media).requireValue()
        repo.sendQuestion("7", PostContent.Text("named"), anonymous = false, attachment = media).requireValue()
        assertNull(bodies[0]["media_upload_id"])
        assertEquals("https://cdn.onvo.me/x.jpg", bodies[0]["media_url"]?.jsonPrimitive?.content)
        assertEquals("up_1", bodies[1]["media_upload_id"]?.jsonPrimitive?.content)
        http.close()
    }

    @Test
    fun catalogSearchSuggestedUsersReportNoteAndSettingsInfo() = runTest {
        var reportBody: JsonObject? = null
        var profileBody: JsonObject? = null
        var linksBody: JsonObject? = null
        val http = mockClient { route, query, body ->
            when (route) {
                "GET /v3/media/spotify/search" -> HttpStatusCode.OK to """
                    {"data":[{"id":"s1","title":"Track","artist":"Singer","image_url":"https://img/1.jpg"}]}
                """.trimIndent()
                "GET /v3/users/suggested" -> {
                    assertEquals("12", query["limit"])
                    HttpStatusCode.OK to """{"data":[{"id":"3","username":"maya","display_name":"Maya","is_verified":true}]}"""
                }
                "POST /v3/reports" -> {
                    reportBody = body
                    HttpStatusCode.OK to """{"data":{"reported":true}}"""
                }
                "GET /v3/settings" -> HttpStatusCode.OK to """
                    {"data":{
                      "user":{"id":"1","username":"@me","email":"a@b.c","gender":"female","country":"SA","plus_active":true},
                      "preferences":{"privacy_status":"private","safety":{"profanity_filter":false},"inbox":{"stop_all":true},
                        "notifications":{"notify_new_like":false},"og":{"accent":"#6D3DF5","tagline":"Ask me"}},
                      "links":[{"id":"l1","type":"ig","url":"https://ig.com/me","title":"My IG"}]
                    }}
                """.trimIndent()
                "POST /v3/settings/preferences" -> HttpStatusCode.OK to """{"data":{"ok":true}}"""
                "GET /v3/settings/blocked" -> HttpStatusCode.OK to """
                    {"data":[
                      {"id":"r1","target_user_id":"5","target_username":"bob","target_display_name":"Bob"},
                      {"id":"r2","target_vuse":"anon_99"}
                    ]}
                """.trimIndent()
                "DELETE /v3/settings/blocked/r2" -> HttpStatusCode.OK to """{"data":{"ok":true}}"""
                "POST /v3/settings/profile" -> {
                    profileBody = body
                    HttpStatusCode.OK to """{"data":{"ok":true}}"""
                }
                "POST /v3/settings/links" -> {
                    linksBody = body
                    HttpStatusCode.OK to """{"data":{"ok":true}}"""
                }
                "GET /v3/devices" -> HttpStatusCode.OK to """
                    {"data":[{
                      "id":"dev1","platform":"ios","device_model":"iPhone",
                      "last_seen_at":"2026-01-01T00:00:00Z","is_current":true,"ip_address":"1.2.3.4"
                    }]}
                """.trimIndent()
                "GET /v3/messages/8/sender-location" -> HttpStatusCode.OK to """
                    {"data":{"country":"SA","city":"Riyadh","lat":24.7,"lng":46.6,"precise":true}}
                """.trimIndent()
                "GET /v3/stories/9/comments" -> HttpStatusCode.OK to """
                    {"data":[{"id":"c1","body":"nice","is_anonymous":false,"likes":1,"liked":false,"created_at":"2026-01-01T00:00:00Z"}]}
                """.trimIndent()
                else -> error("Unexpected route: $route")
            }
        }
        val item = MediaCatalogImpl(http).searchCatalog(CatalogKind.Song, "track").requireValue().single()
        assertEquals("s1", item.id)
        assertEquals("Singer", item.subtitle)
        assertEquals(CatalogKind.Song, item.kind)

        val suggested = SearchRepositoryImpl(http).suggestedUsers(12).requireValue()
        assertEquals("maya", suggested.single().username)

        ReportingRepositoryImpl(http).report(ReportTarget.Post, "42", "spam", "repeated links").requireValue()
        assertEquals("repeated links", reportBody?.get("note")?.jsonPrimitive?.content)

        val noOpHasher =
            object : PasswordHasher {
                override fun hash(plaintext: String): String = plaintext
            }
        val settingsRepo = SettingsRepositoryImpl(http, noOpHasher)
        val info = settingsRepo.fetchSettingsInfo().requireValue()
        assertEquals("me", info.user.username)
        assertEquals("SA", info.user.country)
        assertTrue(info.plusActive)
        assertFalse(info.safety.profanityFilter)
        assertTrue(info.inbox.stopAll)
        assertFalse(info.notifications.notifyNewLike)
        assertEquals("My IG", info.links.single().title)
        assertEquals("#6D3DF5", info.og?.accent)
        settingsRepo.setTheme("dark").requireValue()
        settingsRepo.setLanguage("ar").requireValue()
        settingsRepo.setSafety(SafetySettings(privateAccount = true)).requireValue()
        settingsRepo.setInbox(InboxPrefs(stopAll = true)).requireValue()
        settingsRepo.setNotifications(NotificationPrefs(notifyNewLike = false)).requireValue()

        val blocking = BlockingRepositoryImpl(http)
        val rows = blocking.fetchBlockedRows().requireValue()
        assertEquals(2, rows.size)
        assertFalse(rows[0].isGuest)
        assertTrue(rows[1].isGuest)
        blocking.unblockRow("r2").requireValue()

        val users = UserRepositoryImpl(http, StaticBaseUrlProvider(BackendConfig("", "", "")), LocalFileReader())
        users.updateProfile(
            fullName = "Sara",
            nickname = null,
            bio = "hi",
            socialLinks = listOf(SocialLinkInput(type = "ig", url = "https://ig.com/s", title = "IG")),
            avatarUrl = null,
            country = "SA",
            avatarUploadId = "av_123",
        ).requireValue()
        assertEquals("av_123", profileBody?.get("avatar_upload_id")?.jsonPrimitive?.content)
        assertEquals("SA", profileBody?.get("country")?.jsonPrimitive?.content)
        assertEquals("IG", linksBody?.get("links")?.jsonArray?.single()?.jsonObject?.get("title")?.jsonPrimitive?.content)

        assertEquals("1.2.3.4", AccountControlsImpl(http).devices().requireValue().single().ipAddress)
        val region = QuestionActionsImpl(http).region("8").requireValue()
        assertEquals(24.7, region.lat)
        assertTrue(region.precise)
        assertEquals("2026-01-01T00:00:00Z", StoryDiscussionImpl(http).comments("9").requireValue().single().createdAt)
        http.close()
    }

    @Test
    fun storiesPaginationViewersNotificationsActorsAndAuthErrorDetails() = runTest {
        val http = mockClient { route, query, body ->
            when (route) {
                "GET /v3/auth/status" -> HttpStatusCode.OK to """{"data":{"user":{"id":"1"}}}"""
                "GET /v3/stories" -> {
                    assertEquals("12", query["limit"])
                    HttpStatusCode.OK to """
                        {"data":[{"id":"st1","user_id":"2","username":"ali","image_url":"https://img/s.jpg"}],
                         "meta":{"cursor":"next_st","has_more":true}}
                    """.trimIndent()
                }
                "GET /v3/stories/viewers" -> HttpStatusCode.OK to """
                    {"data":[{"id":"5","username":"@nour","display_name":"Nour","liked":true,"viewed_at":"2026-01-01T00:00:00Z"}]}
                """.trimIndent()
                "GET /v3/notifications" -> HttpStatusCode.OK to """
                    {"data":{"items":[
                      {"id":"n1","type":"story_like","state":"unread","actor_count":2,
                       "actors":[{"id":"2","name":"Ali","username":"ali"},{"id":"3","name":"Sara","username":"sara"}],
                       "payload":{"target_preview":"should hide","target_media_url":"https://cdn/st.jpg"},
                       "destination":{"type":"story","story_id":"9"}},
                      {"id":"n2","type":"bookmark","state":"unread","actor_count":1,
                       "actors":[{"id":"2","name":"Ali","username":"ali"}],
                       "payload":{"target_preview":"saved post"},
                       "destination":{"type":"post","post_id":"77","message_id":"78"}},
                      {"id":"n3","type":"question","state":"unread","actor_count":1,"actors":[],
                       "payload":{"target_preview":"anon q"},
                       "destination":{"type":"inbox","message_id":"90"}}
                    ],"has_more":false}}
                """.trimIndent()
                "POST /v3/notifications/mute" -> {
                    assertEquals("unmute", body?.get("action")?.jsonPrimitive?.content)
                    HttpStatusCode.OK to """{"data":{"muted":false}}"""
                }
                "POST /v3/auth/login" -> {
                    when (body?.get("identifier")?.jsonPrimitive?.content) {
                        "oauth@test.com" -> HttpStatusCode.Unauthorized to """
                            {"error":{
                              "code":"unauthorized","message":"Sign in with provider",
                              "details":{"reason":"oauth_only","providers":["google","apple"],"has_email":true}
                            }}
                        """.trimIndent()
                        "nocred@test.com" -> HttpStatusCode.Unauthorized to """
                            {"error":{
                              "code":"unauthorized","message":"No credentials",
                              "details":{"reason":"no_credentials","support_url":"https://x.com/onvo_me"}
                            }}
                        """.trimIndent()
                        else -> HttpStatusCode.Unauthorized to """
                            {"error":{
                              "code":"unauthorized","message":"Wrong password",
                              "details":{"reason":"invalid_password"}
                            }}
                        """.trimIndent()
                    }
                }
                "POST /v3/auth/reset/submit" -> HttpStatusCode.OK to """{"data":{"ok":true}}"""
                else -> error("Unexpected route: $route")
            }
        }
        val storiesRepo = StoriesRepositoryImpl(http, StaticBaseUrlProvider(BackendConfig("", "", "")), LocalFileReader())
        val feed = storiesRepo.fetchStoriesFeed(PageCursor.FirstPage).requireValue()
        assertTrue(feed.hasMore)
        assertEquals(PageCursor.IdRange(lastId = "next_st"), feed.nextCursor)
        val viewer = storiesRepo.fetchStoryViews("st1", PageCursor.FirstPage).requireValue().viewers.single()
        assertTrue(viewer.isLiked)
        assertEquals("nour", viewer.username)

        val notifsRepo = NotificationsRepositoryImpl(http)
        val notifs = notifsRepo.fetch(PageCursor.FirstPage).requireValue().items
        assertEquals(3, notifs.size)
        assertEquals("", notifs[0].body) // suppressed for story_like
        assertEquals(2, notifs[0].actors.size)
        assertEquals("https://cdn/st.jpg", notifs[0].targetMediaUrl)
        assertEquals(NotificationKind.Bookmark, notifs[1].kind)
        assertEquals(NotificationDestination.Post("77", "78"), notifs[1].destination)
        assertEquals("saved post", notifs[1].body)
        assertEquals(NotificationKind.MessageReceived, notifs[2].kind)
        assertTrue(notifs[2].isGuest)
        notifsRepo.muteSource("77", unmute = true).requireValue()

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val noOpHasher =
            object : PasswordHasher {
                override fun hash(plaintext: String): String = plaintext
            }
        val authRepo = AuthRepositoryImpl(
            http = http,
            secureStorage = InMemorySecureStorage(),
            passwordHasher = noOpHasher,
            webOAuth = object : WebOAuthLauncher {
                override suspend fun launch(authorizationUrl: String, callbackScheme: String) = OAuthLaunchResult.Cancelled
            },
            appleSignIn = object : AppleSignInLauncher {
                override suspend fun launch() = AppleSignInResult.Cancelled
            },
            dispatchers = object : DispatcherProvider {
                override val main: CoroutineDispatcher = testDispatcher
                override val io: CoroutineDispatcher = testDispatcher
                override val default: CoroutineDispatcher = testDispatcher
                override val unconfined: CoroutineDispatcher = testDispatcher
            },
        )
        val oauthErr = assertIs<AppResult.Failure<AppError>>(
            authRepo.login(AuthStrategy.EmailPassword("oauth@test.com", "secret123")),
        ).error
        val oauthOnly = assertIs<AppError.Auth.OAuthOnly>(oauthErr)
        assertEquals(listOf("google", "apple"), oauthOnly.providers)
        assertTrue(oauthOnly.hasEmail)

        val noCredErr = assertIs<AppResult.Failure<AppError>>(
            authRepo.login(AuthStrategy.EmailPassword("nocred@test.com", "secret123")),
        ).error
        assertEquals("https://x.com/onvo_me", assertIs<AppError.Auth.NoCredentials>(noCredErr).supportUrl)

        val badPassErr = assertIs<AppResult.Failure<AppError>>(
            authRepo.login(AuthStrategy.EmailPassword("user@test.com", "wrong")),
        ).error
        assertEquals("Wrong password", assertIs<AppError.Auth.InvalidCredentials>(badPassErr).message)

        authRepo.submitPasswordReset("user@test.com", "ABCD1234", "newpass123").requireValue()
        authRepo.shutdown()
        http.close()
    }

    private class InMemorySecureStorage : SecureStorage {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
        override fun clear() {
            map.clear()
        }
        override fun contains(key: String): Boolean = map.containsKey(key)
    }
}
