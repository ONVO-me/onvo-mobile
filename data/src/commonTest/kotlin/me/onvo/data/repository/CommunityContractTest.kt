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
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.repository.*

class CommunityContractTest {
    @Test
    fun legacyMediaWithoutMetadataStillRendersAnAttachment() {
        val bareRef = Json.parseToJsonElement("""{"id":"123"}""")
        assertTrue(assertIs<PostContent.Music>(buildPostContent(null, "song", bareRef)).track.title.isBlank())
        assertTrue(assertIs<PostContent.Movie>(buildPostContent(null, "movie", bareRef)).movie.title.isBlank())
    }

    private fun client(handler: (String, JsonObject?) -> String) = HttpClient(MockEngine { request ->
        val body = (request.body as? TextContent)?.text?.let { Json.parseToJsonElement(it).jsonObject }
        val payload = handler(request.method.value + " " + request.url.encodedPath, body)
        respond("""{"data":$payload}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }) {
        install(ContentNegotiation) { json() }
        defaultRequest { url("https://api.test/v3/"); contentType(ContentType.Application.Json) }
    }
    private fun <T> AppResult<T, *>.value() = (this as AppResult.Success).value

    @Test fun countryChangesAndMessageRulesUseIndependentPatches() = runTest {
        val http = client { route, body ->
            when (route) {
                "GET /v3/settings" ->
                    """{"user":{"country":"DE"},"preferences":{"inbox":{"allow_only_from_country":true,"dm_countries":{"mode":"none","countries":[]}}}}"""
                "POST /v3/settings/profile" -> {
                    assertEquals<JsonElement?>(Json.parseToJsonElement("""{"country":"FI"}"""), body)
                    """{"ok":true}"""
                }
                "POST /v3/settings/preferences" -> {
                    assertEquals<JsonElement?>(Json.parseToJsonElement(
                        """{"section":"inbox","value":{"question_countries":{"mode":"allow","countries":["FI"]}}}"""
                    ), body)
                    """{"ok":true}"""
                }
                else -> error(route)
            }
        }
        val repo = SettingsRepositoryImpl(http, me.onvo.data.auth.Md5PasswordHasher())
        val prefs = repo.fetchSafety().value()
        assertEquals("DE", prefs.country)
        assertEquals(CountryRule("none"), prefs.dmCountries)
        assertEquals(CountryRule("same"), prefs.questionCountries)
        repo.setCountry("FI").value()
        repo.setCountryRule(CountryChannel.Questions, CountryRule("allow", listOf("FI"))).value()
        http.close()
    }

    @Test fun accountPrivacySendsAScalarAndFollowWaitsForApproval() = runTest {
        val http = client { route, body ->
            when (route) {
                "POST /v3/settings/preferences" -> {
                    assertEquals("privacy_status", body?.get("section")?.jsonPrimitive?.content)
                    assertEquals("private", body?.get("value")?.jsonPrimitive?.content)
                    """{"ok":true}"""
                }
                "GET /v3/users/7" -> """{"id":"7","is_private":true,"viewer":{"follow_requested":true}}"""
                "POST /v3/follows" -> """{"following":false,"requested":true}"""
                "DELETE /v3/follows" -> """{"following":false,"requested":false}"""
                "GET /v3/follow-requests" -> """[{"id":"7","username":"visitor"}]"""
                "POST /v3/follow-requests/approve", "POST /v3/follow-requests/decline", "POST /v3/followers/remove" -> {
                    assertEquals("7", body?.get("target")?.jsonPrimitive?.content)
                    """{"ok":true}"""
                }
                else -> error(route)
            }
        }
        SettingsRepositoryImpl(http, me.onvo.data.auth.Md5PasswordHasher()).update("safety", "privacy_status", true).value()
        val users = UserRepositoryImpl(http, me.onvo.data.config.StaticBaseUrlProvider(me.onvo.data.config.BackendConfig("", "", "")),
            me.onvo.platform.storage.LocalFileReader())
        assertEquals(FollowState(false, true), users.follow("7").value())
        val profile = users.fetchUser(id = "7").value()
        assertTrue(profile.isPrivate && profile.followRequested && !profile.isFollowing)
        assertEquals(FollowState(false), users.unfollow("7").value())
        assertEquals("7", users.fetchFollowRequests(me.onvo.domain.common.PageCursor.FirstPage).value().items.single().id)
        for (action in FollowerAction.entries) users.manageFollower("7", action).value()
        http.close()
    }

    @Test fun safetySettingsReadTheInboxRulesAndAccountPrivacy() = runTest {
        val http = client { route, _ ->
            assertEquals("GET /v3/settings", route)
            """{"preferences":{"privacy_status":"private","safety":{"hide_likes":true},"inbox":{"allow_only_registered":true}}}"""
        }
        val safety = SettingsRepositoryImpl(http, me.onvo.data.auth.Md5PasswordHasher()).fetchSafety().value()
        assertTrue(safety.privateAccount)
        assertTrue(safety.allowOnlyRegistered)
        assertTrue(safety.hideLikes)
        assertTrue(safety.allowAnonStories)
        http.close()
    }

    @Test fun notificationBadgeIncludesIncomingFollowRequests() = runTest {
        val http = client { route, _ ->
            assertEquals("GET /v3/auth/status", route)
            """{"user":{"id":"3","username":"owner"},"counts":{"unread_notifications":2,"pending_follow_requests":3}}"""
        }
        val users = UserRepositoryImpl(http, me.onvo.data.config.StaticBaseUrlProvider(me.onvo.data.config.BackendConfig("", "", "")),
            me.onvo.platform.storage.LocalFileReader())
        assertEquals(5, users.fetchCurrentUser().value().counts.notifications)
        http.close()
    }

    @Test fun email_confirmation_is_independent_of_the_profile_badge() = runTest {
        val http = client { route, _ ->
            when (route) {
                "GET /v3/settings" -> """{"user":{"email":"me@example.test","email_verified":true,"is_verified":false}}"""
                "POST /v3/auth/verify/request" -> """{"ok":true}"""
                else -> error(route)
            }
        }
        val controls = AccountControlsImpl(http)
        assertEquals(EmailStatus("me@example.test", true), controls.emailStatus().value())
        controls.resendVerification().value()
        http.close()
    }

    @Test fun post_audience_and_topic_are_sent_together() = runTest {
        val http = client { route, body ->
            when (route) {
                "POST /v3/posts" -> {
                    assertEquals("followers", body!!["visibility"]!!.jsonPrimitive.content)
                    assertEquals("business_finance", body["category"]!!.jsonPrimitive.content)
                    """{"post_id":"3","message_id":"9"}"""
                }
                "GET /v3/posts/3" -> """[{"id":"9","post_id":"3","body":"hello","is_root":true,"visibility":"followers","author":{"id":"1","username":"me"}}]"""
                else -> error(route)
            }
        }
        val visibility = me.onvo.domain.feature.feed.PostVisibility.Followers
        val post = FeedRepositoryImpl(http).createPost(me.onvo.domain.feature.feed.PostContent.Text("hello"),
            visibility, null, me.onvo.domain.feature.feed.PostCategory.Business).value()
        assertEquals(visibility, post.visibility)
        http.close()
    }

    @Test fun catalog_posts_reference_provider_ids_and_decode_trusted_cards() = runTest {
        val http = client { route, _ ->
            when (route) {
                "GET /v3/media/spotify/search" ->
                    """[{"id":"22","title":"Music","artist":"Artist","image_url":"https://example.test/cover","duration_ms":90000}]"""
                "GET /v3/media/movies/search" ->
                    """[{"id":"7","kind":"tv","title":"One","poster_url":"https://example.test/tv.jpg"}]"""
                else -> error(route)
            }
        }
        val catalog = MediaCatalogImpl(http)
        val song = catalog.search(CatalogKind.Song, "test & artist").value().single()
        val series = catalog.search(CatalogKind.Television, "show").value().single()
        val track = buildJsonObject { putContent(song, null) }["media"]!!.jsonObject
        assertEquals(setOf("type","id"), track.keys)
        assertEquals("song", track["type"]!!.jsonPrimitive.content)
        assertEquals("tv", buildJsonObject { putContent(series, null) }["media"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
        val snapshot = Json.parseToJsonElement("""{"type":"song","id":"22","title":"Music","image":"https://example.test/cover","subtitle":"Artist","meta":{"duration":90000}}""")
        assertEquals(song, buildPostContent(null, "song", snapshot))
        http.close()
    }

    @Test fun search_preserves_the_signed_in_viewers_relationship() = runTest {
        val http = client { route, _ ->
            assertEquals("GET /v3/users/search", route)
            """[{"id":"4","username":"lee","is_following":true},{"id":"7","username":"pat","is_following":false}]"""
        }
        val users = SearchRepositoryImpl(http).searchUsers("test").value()
        assertEquals(listOf(true, false), users.map { it.isFollowing })
        http.close()
    }

    @Test fun session_and_account_controls_use_the_server_response() = runTest {
        val http = client { route, body ->
            when (route) {
                "GET /v3/devices" -> """[{"id":"7","is_current":true,"platform":"android","last_seen_at":"2026-01-01T10:00:00Z"}]"""
                "DELETE /v3/devices/8" -> """{"ok":false}"""
                "POST /v3/settings/safety/blocked-words" -> {
                    assertEquals("TEST", body!!["words"]!!.jsonArray.single().jsonPrimitive.content)
                    """{"blocked_words":["test"]}"""
                }
                "GET /v3/settings" -> """{"user":{"gender":"Other"},"preferences":{"og":{"accent":"#445566","tagline":"Hi"}}}"""
                "PUT /v3/settings/og" -> {
                    assertEquals("Hi", body!!["tagline"]!!.jsonPrimitive.content)
                    """{"ok":true,"og":{"accent":"#445566","tagline":"Hi"}}"""
                }
                else -> error(route)
            }
        }
        val account = AccountControlsImpl(http)
        assertTrue(account.devices().value().single().current)
        assertIs<AppResult.Failure<*>>(account.revoke("8"))
        assertEquals(listOf("test"), account.saveBlockedWords(listOf("TEST")).value())
        assertEquals("Other", account.gender().value())
        val card = LinkCard("#445566", "Hi")
        assertEquals(card, account.linkCard().value())
        account.saveLinkCard(card).value()
        http.close()
    }

    @Test fun quiet_hours_and_archive_windows_are_distinct() = runTest {
        val http = client { route, body ->
            when (route) {
                "GET /v3/settings/schedules" ->
                    """[{"id":"4","type":"quiet_hours","starts_at":"22:30:00","ends_at":"06:00:00"},{"id":"5","type":"auto_archive","starts_at":"03:00","ends_at":"04:00"}]"""
                "POST /v3/settings/schedules" -> {
                    assertEquals("auto_archive", body!!["type"]!!.jsonPrimitive.content)
                    assertEquals("02:00", body["ends_at"]!!.jsonPrimitive.content)
                    """{"id":"6"}"""
                }
                "DELETE /v3/settings/schedules/6" -> """{"ok":true}"""
                else -> error(route)
            }
        }
        val repo = AccountControlsImpl(http)
        assertEquals(DailyWindow("4", "22:30", "06:00"), repo.schedules(ScheduleType.Quiet).value().single())
        assertEquals("5", repo.schedules(ScheduleType.Archive).value().single().id)
        assertEquals("6", repo.addHours(ScheduleType.Archive, "23:00", "02:00").value())
        repo.removeHours("6").value()
        http.close()
    }

    @Test fun story_replies_send_numeric_parent_and_hide_anonymous_authors() = runTest {
        val guest = """{"id":"9","author":{"id":"3","username":"someone"},"body":"hello","is_anonymous":true,"likes":0,"liked":false}"""
        val http = client { route, body ->
            when (route) {
                "GET /v3/stories/7/comments" ->
                    """[{"id":"8","author":{"id":"2","username":"sam"},"body":"hi","is_anonymous":false,"likes":0,"liked":false,"replies":[$guest]}]"""
                "POST /v3/stories/7/comments" -> {
                    assertEquals(JsonPrimitive(8), body!!["parent_comment_id"])
                    assertEquals(JsonPrimitive(true), body["is_anonymous"])
                    assertEquals("hello", body["body"]!!.jsonPrimitive.content)
                    guest
                }
                "PATCH /v3/stories/7" -> """{"ok":true}"""
                "POST /v3/stories/comments/9/likes" -> """{"liked":true}"""
                "DELETE /v3/stories/comments/9/likes" -> """{"liked":false}"""
                else -> error(route)
            }
        }
        val repo = StoryDiscussionImpl(http)
        val root = repo.comments("7").value().single()
        assertEquals("sam", root.author?.username)
        assertNull(root.replies.single().author)
        assertNull(repo.comment("7", " hello ", "8", true).value().author)
        assertIs<AppResult.Failure<*>>(repo.comment("7", "hello", "bad", true))
        assertTrue(repo.likeComment("9", true).value())
        assertFalse(repo.likeComment("9", false).value())
        repo.editCaption("7", "updated").value()
        http.close()
    }

    @Test fun notification_and_inbox_actions_require_acknowledgement() = runTest {
        val http = client { route, body ->
            when (route) {
                "DELETE /v3/notifications/7" -> """{"removed":true}"""
                "POST /v3/notifications/mute" -> {
                    assertEquals(JsonPrimitive(12), body!!["target_id"])
                    """{"muted":true}"""
                }
                "POST /v3/messages/archive" -> {
                    assertEquals(JsonPrimitive(8), body!!["ids"]!!.jsonArray.single())
                    """{"affected":1}"""
                }
                "DELETE /v3/messages" -> """{"affected":0}"""
                "POST /v3/messages/4/unsend" -> """{"ok":true}"""
                "POST /v3/mutes" -> {
                    assertEquals("guest-alias", body!!["target_vuse"]!!.jsonPrimitive.content)
                    assertEquals("unmute", body["action"]!!.jsonPrimitive.content)
                    """{"muted":false}"""
                }
                else -> error(route)
            }
        }
        val notifications = NotificationsRepositoryImpl(http)
        notifications.remove("7").value()
        notifications.muteSource("12").value()
        assertIs<AppResult.Failure<*>>(notifications.muteSource("bad"))
        val inbox = MessagingRepositoryImpl(http)
        inbox.archive("8").value()
        assertIs<AppResult.Failure<*>>(inbox.deleteConversation("8"))
        val actions = QuestionActionsImpl(http)
        actions.unsend("4").value()
        assertFalse(actions.muteGuest("guest-alias", false).value())
        http.close()
    }
}
