package me.onvo.data.demo

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import me.onvo.data.http.StorageKeys
import me.onvo.platform.storage.SecureStorage

/**
 * Debug / E2E offline demo transport porting `apps/ios/Sources/Demo/DemoMode.swift`.
 *
 * When `demoMode = true` (e.g. Android `--ez onvo_demo true`, iOS `--demo`, Desktop `--demo`),
 * plug [DemoModeEngine.create] into `ApiClientFactory` and [DemoModeEngine.createDemoSecureStorage]
 * into Koin so the app boots straight into a signed-in session (`maya`, id `1`) with complete
 * realistic JSON fixtures and zero live backend dependency or real Keychain mutation.
 */
object DemoModeEngine {
    const val DEMO_ACCESS_TOKEN = "demo-access-token"
    const val DEMO_REFRESH_TOKEN = "demo-refresh-token"
    const val DEMO_VUSE = "demo"

    /** Returns an [HttpClientEngineFactory] serving [DemoFixtures] for every `/v3/` route. */
    fun create(): HttpClientEngineFactory<MockEngineConfig> =
        object : HttpClientEngineFactory<MockEngineConfig> {
            override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine =
                MockEngine { request ->
                    val rawPath = request.url.encodedPath
                    val relPath =
                        when {
                            rawPath.contains("/v3/") -> rawPath.substringAfter("/v3/")
                            else -> rawPath.trimStart('/')
                        }.trimEnd('/')
                    val query =
                        request.url.parameters.names().associateWith { name ->
                            request.url.parameters[name].orEmpty()
                        }
                    val (status, body) = DemoFixtures.response(request.method, relPath, query)
                    respond(
                        content = body,
                        status = status,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
        }

    /** Seeds synthetic demo credentials into [secureStorage] so [AuthRepositoryImpl] boots signed in. */
    fun seedSession(secureStorage: SecureStorage) {
        secureStorage.putString(StorageKeys.ACCESS_TOKEN, DEMO_ACCESS_TOKEN)
        secureStorage.putString(StorageKeys.REFRESH_TOKEN, DEMO_REFRESH_TOKEN)
        secureStorage.putString(StorageKeys.VUSE, DEMO_VUSE)
    }

    /**
     * In-memory [SecureStorage] pre-seeded with demo credentials so demo / E2E runs never touch
     * a real user's Keychain or EncryptedSharedPreferences.
     */
    fun createDemoSecureStorage(): SecureStorage = DemoSecureStorage().also { seedSession(it) }

    private class DemoSecureStorage : SecureStorage {
        private val store = mutableMapOf<String, String>()

        override fun putString(
            key: String,
            value: String,
        ) {
            store[key] = value
        }

        override fun getString(key: String): String? = store[key]

        override fun remove(key: String) {
            store.remove(key)
        }

        override fun clear() {
            store.clear()
        }

        override fun contains(key: String): Boolean = key in store
    }
}

/**
 * Canned v3 JSON fixtures ported from `apps/ios/Sources/Demo/DemoMode.swift`, with fixes for:
 *  - `dmThread` items now carry `sender_id` and `recipient_id` (iOS bug #3 / #28),
 *  - `GET posts/{id}` serves a full canonical thread (`is_root: true` + nested replies),
 *  - `GET dms/unread/count` serves `{"unread": 3}`,
 *  - `GET notifications` carries explicit `destination` objects + `bookmark` item,
 *  - `GET stories` includes future `expires_at` timestamps.
 */
@OptIn(ExperimentalTime::class)
object DemoFixtures {
    const val GUEST_AVATAR_URL =
        "https://www.gravatar.com/avatar/00000000000000000000000000000000?d=mp&f=y&s=240"

    private val avatarMap =
        mapOf(
            "maya" to "https://randomuser.me/api/portraits/women/68.jpg",
            "noah" to "https://randomuser.me/api/portraits/men/32.jpg",
            "sara_r" to "https://randomuser.me/api/portraits/women/65.jpg",
            "devp" to "https://randomuser.me/api/portraits/men/45.jpg",
            "lina" to "https://randomuser.me/api/portraits/women/44.jpg",
            "theo" to "https://randomuser.me/api/portraits/men/55.jpg",
            "aria" to "https://randomuser.me/api/portraits/women/90.jpg",
            "sol" to "https://randomuser.me/api/portraits/men/22.jpg",
            "imani" to "https://randomuser.me/api/portraits/women/33.jpg",
            "theo2" to "https://randomuser.me/api/portraits/men/76.jpg",
            "priya" to "https://randomuser.me/api/portraits/women/12.jpg",
            "marco" to "https://randomuser.me/api/portraits/men/19.jpg",
            "yuki" to "https://randomuser.me/api/portraits/women/79.jpg",
            "hana" to "https://randomuser.me/api/portraits/women/57.jpg",
            "ada" to "https://randomuser.me/api/portraits/women/85.jpg",
            "noahb" to "https://randomuser.me/api/portraits/men/91.jpg",
        )

    fun avatar(username: String): String =
        avatarMap[username] ?: "https://randomuser.me/api/portraits/lego/1.jpg"

    private fun agoMinutes(minutes: Int): String =
        (Clock.System.now() - minutes.minutes).toString()

    private fun agoHours(hours: Int): String =
        (Clock.System.now() - hours.hours).toString()

    private fun agoSeconds(seconds: Int): String =
        (Clock.System.now() - seconds.seconds).toString()

    private fun inHours(hours: Int): String =
        (Clock.System.now() + hours.hours).toString()

    private fun ok(json: String): Pair<HttpStatusCode, String> = HttpStatusCode.OK to json

    fun response(
        method: HttpMethod,
        path: String,
        query: Map<String, String> = emptyMap(),
    ): Pair<HttpStatusCode, String> {
        if (method != HttpMethod.Get) {
            return writeResponse(method, path)
        }
        return when {
            path == "auth/status" -> ok(statusJson())
            path == "feed/home" || path == "posts" -> ok(feedJson())
            path.startsWith("posts/category/") -> ok(feedJson())
            path == "posts/inbox" -> ok(inboxJson(archived = query["archived"] == "1"))
            path == "posts/sent" -> ok(sentJson())
            path == "posts/bookmarks" -> ok(bookmarksJson())
            path.startsWith("posts/") && (path.endsWith("/likers") || path.endsWith("/reposters")) ->
                ok(suggestedJson(null))
            path.startsWith("posts/") -> ok(threadJson(path.removePrefix("posts/")))
            path == "stories" -> ok(storiesJson())
            path == "stories/viewers" -> ok(storyViewersJson())
            path.startsWith("stories/") && path.endsWith("/comments") -> ok(storyCommentsJson())
            path.startsWith("stories/") && path.endsWith("/likers") -> ok(suggestedJson(null))
            path.startsWith("stories/") -> ok(singleStoryJson(path.removePrefix("stories/")))
            path == "users/suggested" -> ok(suggestedJson(null))
            path == "users/search" -> ok(suggestedJson(query["q"]))
            path == "follow-requests" -> ok(emptyArrayJson())
            path.startsWith("users/follows/") -> ok(suggestedJson(null))
            path.startsWith("users/") && path.endsWith("/posts") -> ok(userPostsJson())
            path.startsWith("users/") -> ok(profileJson())
            path == "notifications" -> ok(notificationsJson())
            path == "subscriptions/me" -> ok(plusStatusJson())
            path == "dms" -> ok(conversationsJson())
            path == "dms/unread/count" -> ok("""{"data":{"unread":3}}""")
            path.startsWith("dms/") -> ok(dmThreadJson(path.removePrefix("dms/")))
            path == "settings" -> ok(settingsJson())
            path == "settings/schedules" -> ok(schedulesJson())
            path == "settings/blocked" -> ok(emptyArrayJson())
            path == "settings/safety/blocked-words" -> ok("""{"data":{"blocked_words":[]}}""")
            path == "settings/username/check" -> ok("""{"data":{"available":true}}""")
            path == "devices" -> ok(devicesJson())
            path == "media/spotify/search" -> ok(spotifySearchJson())
            path == "media/movies/search" -> ok(moviesSearchJson())
            else -> ok("""{"data":{"ok":true}}""")
        }
    }

    private fun writeResponse(
        method: HttpMethod,
        path: String,
    ): Pair<HttpStatusCode, String> = when {
        path == "auth/login" ||
            path == "auth/register" ||
            path == "auth/refresh" ||
            path == "auth/apple" ||
            path == "auth/ott/exchange" ->
            ok(
                """{"data":{"access_token":"${DemoModeEngine.DEMO_ACCESS_TOKEN}",""" +
                    """"refresh_token":"${DemoModeEngine.DEMO_REFRESH_TOKEN}",""" +
                    """"token_type":"Bearer","expires_in":900,"vuse":"${DemoModeEngine.DEMO_VUSE}"}}""",
            )
        path == "auth/token" ->
            ok("""{"data":{"token":"demo-anon-token","vuse":"demo-anon"}}""")
        path == "auth/exists" -> ok("""{"data":{"exists":true}}""")
        path == "likes" -> ok("""{"data":{"liked":${method == HttpMethod.Post}}}""")
        path == "bookmarks" -> ok("""{"data":{"bookmarked":${method == HttpMethod.Post}}}""")
        path == "follows" -> ok("""{"data":{"following":${method == HttpMethod.Post},"requested":false}}""")
        path == "reports" -> ok("""{"data":{"reported":true}}""")
        path == "mutes" -> ok("""{"data":{"muted":true}}""")
        path == "feed/seen" -> ok("""{"data":{"marked":1}}""")
        path == "feed/events" -> ok("""{"data":{"recorded":1}}""")
        path == "dms" -> ok("""{"data":{"id":"409"}}""")
        path.startsWith("dms/") && path.endsWith("/read") -> ok("""{"data":{"read":1}}""")
        path == "posts" -> ok("""{"data":{"post_id":"106","message_id":"106"}}""")
        path.startsWith("posts/") && path.endsWith("/replies") ->
            ok(
                """{"data":{"id":"999","post_id":"101","parent_message_id":"101","body":"Demo reply",""" +
                    """"is_root":false,"is_anonymous":false,"author":${author("1", "maya", "Maya Adeyemi", true)},""" +
                    """"counts":{"likes":0,"reposts":0,"replies":0,"bookmarks":0},""" +
                    """"viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"${agoSeconds(1)}"}}""",
            )
        path == "messages" -> ok("""{"data":{"id":"205"}}""")
        path == "messages/reply" -> ok("""{"data":{"post_id":"201","reply_id":"2010"}}""")
        path == "messages/seen" || path == "messages/archive" || path == "messages/unarchive" ->
            ok("""{"data":{"affected":1}}""")
        path == "messages/repost" ->
            ok("""{"data":{"kind":"repost","message_id":"101","reposted":true,"id":"109","post_id":"109"}}""")
        path.startsWith("messages/") && method == HttpMethod.Patch ->
            ok("""{"data":{"id":"${path.removePrefix("messages/")}"}}""")
        path.startsWith("notifications/") && path.endsWith("/read") -> ok("""{"data":{"read":true}}""")
        path.startsWith("notifications/") && method == HttpMethod.Delete -> ok("""{"data":{"removed":true}}""")
        path == "notifications/mute" -> ok("""{"data":{"muted":true}}""")
        path == "subscriptions/portal" -> ok("""{"data":{"url":"https://onvo.me/plus"}}""")
        path == "subscriptions/apple" -> ok(plusStatusJson())
        path == "stories" && method == HttpMethod.Post -> ok("""{"data":{"id":"99"}}""")
        else -> ok("""{"data":{"ok":true}}""")
    }

    private fun author(
        id: String,
        username: String,
        displayName: String,
        verified: Boolean = false,
        bio: String? = null,
    ): String {
        val bioJson = bio?.let { "\"$it\"" } ?: "null"
        return """{"id":"$id","username":"$username","display_name":"$displayName",""" +
            """"avatar_url":"${avatar(username)}","is_verified":$verified,"bio":$bioJson}"""
    }

    private fun statusJson(): String = """
        {"data":{
          "user":{
            "id":"1","username":"maya","display_name":"Maya Adeyemi",
            "avatar_url":"${avatar("maya")}","is_verified":true,"email_verified":true,"plus_active":false
          },
          "counts":{"unread_notifications":3,"pending_follow_requests":0,"unread_messages":3,"pending_inbox":4},
          "vuse":"${DemoModeEngine.DEMO_VUSE}",
          "guest_avatar_url":"$GUEST_AVATAR_URL"
        }}
    """.trimIndent()

    private fun feedJson(): String = """
        {"data":{"items":[
          {
            "id":"101","post_id":"101","is_root":true,
            "body":"the new liquid glass timeline is unreal — everything just floats",
            "is_anonymous":false,"is_reply":false,
            "author":${author("2", "noah", "Noah Carter", true)},
            "counts":{"likes":312,"reposts":41,"replies":18,"bookmarks":12},
            "viewer":{"liked":true,"bookmarked":false,"reposted":false},
            "created_at":"${agoHours(2)}"
          },
          {
            "id":"102","post_id":"102","is_root":true,
            "body":"consistency beats motivation, every time. show up on the boring days and the rest follows.",
            "is_anonymous":false,"is_reply":false,
            "author":${author("3", "sara_r", "Sara Rahman", true)},
            "question":{
              "id":"1002","body":"best advice you'd give your younger self?",
              "created_at":"${agoHours(3)}","sender_vuse":"anon","is_anonymous":true
            },
            "counts":{"likes":128,"reposts":12,"replies":9,"bookmarks":4},
            "viewer":{"liked":false,"bookmarked":false,"reposted":false},
            "created_at":"${agoHours(3)}"
          },
          {
            "id":"103","post_id":"103","is_root":true,
            "body":"shipped my side project tonight. small wins still count",
            "is_anonymous":false,"is_reply":false,
            "author":${author("4", "devp", "Dev Patel")},
            "counts":{"likes":204,"reposts":19,"replies":31,"bookmarks":7},
            "viewer":{"liked":false,"bookmarked":false,"reposted":false},
            "created_at":"${agoHours(5)}"
          },
          {
            "id":"104","post_id":"104","is_root":true,
            "body":"morning walk, then back to building. the good internet still exists here",
            "is_anonymous":false,"is_reply":false,
            "author":${author("5", "lina", "Lina Park", true)},
            "counts":{"likes":88,"reposts":7,"replies":12,"bookmarks":2},
            "viewer":{"liked":false,"bookmarked":false,"reposted":false},
            "created_at":"${agoHours(7)}"
          },
          {
            "id":"105","post_id":"105","is_root":true,
            "body":"asked you all anything and the answers landed right here. love this place.",
            "is_anonymous":false,"is_reply":false,
            "author":${author("6", "theo", "Theo Larsson")},
            "counts":{"likes":61,"reposts":4,"replies":8,"bookmarks":1},
            "viewer":{"liked":false,"bookmarked":false,"reposted":false},
            "created_at":"${agoHours(9)}"
          }
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    private fun threadJson(postId: String): String {
        val id = postId.ifBlank { "101" }
        return """
            {"data":[
              {
                "id":"$id","post_id":"$id","is_root":true,
                "body":"the new liquid glass timeline is unreal — everything just floats",
                "is_anonymous":false,"is_reply":false,
                "author":${author("2", "noah", "Noah Carter", true)},
                "counts":{"likes":312,"reposts":41,"replies":2,"bookmarks":12},
                "viewer":{"liked":true,"bookmarked":false,"reposted":false},
                "created_at":"${agoHours(2)}"
              },
              {
                "id":"1101","post_id":"$id","parent_message_id":"$id","is_root":false,
                "body":"completely agree, the animations feel super crisp",
                "is_anonymous":false,"is_reply":true,
                "author":${author("3", "sara_r", "Sara Rahman", true)},
                "counts":{"likes":14,"reposts":0,"replies":1,"bookmarks":0},
                "viewer":{"liked":false,"bookmarked":false,"reposted":false},
                "created_at":"${agoMinutes(85)}"
              },
              {
                "id":"1102","post_id":"$id","parent_message_id":"1101","is_root":false,
                "body":"wait until you try Arabic RTL mode too!",
                "is_anonymous":false,"is_reply":true,
                "author":${author("1", "maya", "Maya Adeyemi", true)},
                "counts":{"likes":6,"reposts":0,"replies":0,"bookmarks":0},
                "viewer":{"liked":true,"bookmarked":false,"reposted":false},
                "created_at":"${agoMinutes(40)}"
              }
            ]}
        """.trimIndent()
    }

    private fun storiesJson(): String {
        val entries =
            listOf(
                Triple("2", "noah", "Noah"),
                Triple("5", "lina", "Lina"),
                Triple("7", "aria", "Aria"),
                Triple("8", "sol", "Sol"),
                Triple("3", "sara_r", "Sara"),
                Triple("10", "imani", "Imani"),
            ).mapIndexed { i, (uid, handle, name) ->
                """{"id":"${i + 1}","user_id":"$uid","username":"$handle","display_name":"$name",""" +
                    """"avatar_url":"${avatar(handle)}","image_url":"${avatar(handle)}",""" +
                    """"caption":"the new build is live","created_at":"${agoMinutes((i + 1) * 30)}",""" +
                    """"expires_at":"${inHours(12)}","likes_count":${20 - i},""" +
                    """"viewers_count":${60 - i * 5},"liked":false,"seen":${i > 2}}"""
            }.joinToString(",")
        return """{"data":[$entries],"meta":{"cursor":null,"has_more":false}}"""
    }

    private fun singleStoryJson(storyId: String): String = """
        {"data":{
          "id":"$storyId","user_id":"2","username":"noah","display_name":"Noah Carter",
          "avatar_url":"${avatar("noah")}","image_url":"${avatar("noah")}",
          "caption":"liquid glass everywhere",
          "created_at":"${agoHours(1)}","expires_at":"${inHours(12)}",
          "likes_count":18,"viewers_count":42,"liked":false,"seen":false
        }}
    """.trimIndent()

    private fun storyViewersJson(): String = """
        {"data":[
          {"id":"3","username":"sara_r","display_name":"Sara Rahman",
           "avatar_url":"${avatar("sara_r")}","liked":true,"viewed_at":"${agoMinutes(10)}"},
          {"id":"5","username":"lina","display_name":"Lina Park",
           "avatar_url":"${avatar("lina")}","liked":false,"viewed_at":"${agoMinutes(25)}"}
        ]}
    """.trimIndent()

    private fun storyCommentsJson(): String = """
        {"data":[
          {"id":"sc1","author":{"id":"3","username":"sara_r","display_name":"Sara Rahman",
           "avatar_url":"${avatar("sara_r")}"},"body":"love this!","is_anonymous":false,
           "likes":3,"liked":false,"created_at":"${agoMinutes(15)}","replies":[]}
        ]}
    """.trimIndent()

    private fun suggestedJson(query: String?): String {
        val people =
            listOf(
                listOf("10", "imani", "Imani Cole", "true", "Designer · building in the open"),
                listOf("11", "theo2", "Theo Larsson", "false", "Photographer & coffee enthusiast"),
                listOf("12", "priya", "Priya Nair", "true", "Writing about tech & calm software"),
                listOf("13", "marco", "Marco Ruiz", "false", "Indie dev. Shipping weird apps."),
                listOf("14", "yuki", "Yuki Tanaka", "true", "Illustrator. Tiny worlds."),
                listOf("15", "hana", "Hana Wolfe", "false", "Runner, reader, occasional poet"),
                listOf("16", "ada", "Ada Okoye", "true", "Founder · fintech for everyone"),
                listOf("17", "noahb", "Noah Berg", "false", "Music producer. Late nights"),
            )
        val q = query?.trim()?.lowercase().orEmpty()
        val filtered =
            if (q.isEmpty()) {
                people
            } else {
                people.filter { it[1].lowercase().contains(q) || it[2].lowercase().contains(q) }
            }
        val items =
            filtered.joinToString(",") { p ->
                author(p[0], p[1], p[2], p[3].toBoolean(), p[4])
            }
        return """{"data":[$items]}"""
    }

    private fun inboxJson(archived: Boolean): String {
        if (archived) {
            return """
                {"data":{"items":[
                  {"id":"210","body":"archived demo question","is_anonymous":true,"is_reply":false,
                   "is_seen":true,"is_archived":true,"sender_vuse":"z9y8x7",
                   "sender_hint":{"state":"locked"},"counts":{},"viewer":{},"created_at":"${agoHours(24)}"}
                ],"next_cursor":null,"has_more":false}}
            """.trimIndent()
        }
        return """
            {"data":{"items":[
              {"id":"201","body":"what's a song you have on repeat right now?","is_anonymous":true,
               "is_reply":false,"is_seen":false,"sender_vuse":"a1b2c3","sender_hint":{"state":"locked"},
               "counts":{},"viewer":{},"created_at":"${agoMinutes(12)}"},
              {"id":"202","body":"biggest lesson you learned this year?","is_anonymous":true,
               "is_reply":false,"is_seen":false,"sender_vuse":"d4e5f6","sender_hint":{"state":"locked"},
               "counts":{},"viewer":{},"created_at":"${agoMinutes(58)}"},
              {"id":"203","body":"favourite place you've ever travelled to?","is_anonymous":true,
               "is_reply":false,"is_seen":true,"sender_vuse":"g7h8i9","sender_hint":{"state":"locked"},
               "counts":{},"viewer":{},"created_at":"${agoHours(3)}"},
              {"id":"204","body":"coffee or tea — and how do you take it?","is_anonymous":true,
               "is_reply":false,"is_seen":true,"sender_vuse":"j0k1l2","sender_hint":{"state":"locked"},
               "counts":{},"viewer":{},"created_at":"${agoHours(5)}"}
            ],"next_cursor":null,"has_more":false}}
        """.trimIndent()
    }

    private fun sentJson(): String = """
        {"data":{"items":[
          {"id":"250","body":"any book recs for this weekend?","is_anonymous":true,"is_reply":false,
           "author":${author("2", "noah", "Noah Carter", true)},
           "sent_status":{"answered":false,"receipt":{"state":"revealed","status":"delivered"}},
           "created_at":"${agoHours(1)}"}
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    private fun bookmarksJson(): String = """
        {"data":{"items":[
          {"id":"102","post_id":"102","is_root":true,
           "body":"consistency beats motivation, every time. show up on the boring days and the rest follows.",
           "is_anonymous":false,"is_reply":false,
           "author":${author("3", "sara_r", "Sara Rahman", true)},
           "counts":{"likes":128,"reposts":12,"replies":9,"bookmarks":4},
           "viewer":{"liked":false,"bookmarked":true,"reposted":false},
           "created_at":"${agoHours(3)}"}
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    private fun notificationsJson(): String = """
        {"data":{"items":[
          {"id":"301","type":"like","state":"unread","actor_id":"2","target_id":"101",
           "actors":[
             {"id":"2","name":"Noah Carter","username":"noah","avatar_url":"${avatar("noah")}"},
             {"id":"5","name":"Lina Park","username":"lina","avatar_url":"${avatar("lina")}"}
           ],
           "actor_count":12,"payload":{"target_preview":"the new liquid glass timeline is unreal"},
           "destination":{"type":"post","post_id":"101"},"created_at":"${agoMinutes(18)}"},
          {"id":"302","type":"follow","state":"unread","actor_id":"10",
           "actors":[{"id":"10","name":"Imani Cole","username":"imani","avatar_url":"${avatar("imani")}"}],
           "actor_count":1,"destination":{"type":"profile","username":"imani"},"created_at":"${agoMinutes(50)}"},
          {"id":"303","type":"reply","state":"unread","actor_id":"3","target_id":"102",
           "actors":[{"id":"3","name":"Sara Rahman","username":"sara_r","avatar_url":"${avatar("sara_r")}"}],
           "actor_count":1,"payload":{"target_preview":"consistency beats motivation, every time."},
           "destination":{"type":"post","post_id":"102","message_id":"1101"},"created_at":"${agoHours(2)}"},
          {"id":"304","type":"bookmark","state":"read","actor_id":"4","target_id":"103",
           "actors":[{"id":"4","name":"Dev Patel","username":"devp","avatar_url":"${avatar("devp")}"}],
           "actor_count":1,"payload":{"target_preview":"shipped my side project tonight"},
           "destination":{"type":"post","post_id":"103"},"created_at":"${agoHours(4)}"},
          {"id":"305","type":"question","state":"read","actor_id":null,"target_id":"201",
           "actors":[],"actor_count":1,"destination":{"type":"inbox","message_id":"201"},
           "created_at":"${agoHours(6)}"}
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    private fun profileJson(): String = """
        {"data":{
          "id":"1","username":"maya","display_name":"Maya Adeyemi","avatar_url":"${avatar("maya")}",
          "is_verified":true,"bio":"Designer & builder. Liquid glass enthusiast. Ask me anything",
          "tagline":"Ask me anything","plus_active":false,
          "counts":{"followers":1284,"following":342,"posts":86},
          "viewer":{"is_following":false,"is_muted":false},
          "links":[
            {"id":"1","type":"ig","url":"https://instagram.com/maya"},
            {"id":"2","type":"gh","url":"https://github.com/maya"},
            {"id":"3","type":"tw","url":"https://x.com/maya"}
          ]
        }}
    """.trimIndent()

    private fun userPostsJson(): String = """
        {"data":{"items":[
          {"id":"501","post_id":"501","is_root":true,
           "body":"redesigned the whole feed around liquid glass this month. so happy with how it floats.",
           "is_anonymous":false,"is_reply":false,
           "author":${author("1", "maya", "Maya Adeyemi", true)},
           "counts":{"likes":420,"reposts":53,"replies":27,"bookmarks":9},
           "viewer":{"liked":true,"bookmarked":false,"reposted":false},"created_at":"${agoHours(6)}"},
          {"id":"502","post_id":"502","is_root":true,
           "body":"design tip: motion should explain, not decorate.",
           "is_anonymous":false,"is_reply":false,
           "author":${author("1", "maya", "Maya Adeyemi", true)},
           "counts":{"likes":233,"reposts":31,"replies":14,"bookmarks":5},
           "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"${agoHours(28)}"},
          {"id":"503","post_id":"503","is_root":true,
           "body":"answering a few of your questions tonight — drop one on my profile",
           "is_anonymous":false,"is_reply":false,
           "author":${author("1", "maya", "Maya Adeyemi", true)},
           "counts":{"likes":98,"reposts":6,"replies":40,"bookmarks":2},
           "viewer":{"liked":false,"bookmarked":false,"reposted":false},"created_at":"${agoHours(50)}"}
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    private fun conversationsJson(): String = """
        {"data":{"items":[
          {"peer":${author("2", "noah", "Noah Carter", true)},
           "last_message":{"id":"408","body":"you're the best","created_at":"${agoSeconds(60)}",
             "sender_id":"2","recipient_id":"1"},"unread":2},
          {"peer":${author("3", "sara_r", "Sara Rahman", true)},
           "last_message":{"id":"8","body":"sent the draft over","created_at":"${agoHours(2)}",
             "sender_id":"3","recipient_id":"1"},"unread":1},
          {"peer":${author("4", "devp", "Dev Patel")},
           "last_message":{"id":"7","body":"sounds good, talk tomorrow","created_at":"${agoHours(26)}",
             "sender_id":"1","recipient_id":"4"},"unread":0},
          {"peer":${author("14", "yuki", "Yuki Tanaka", true)},
           "last_message":{"id":"6","body":"loved the illustration!","created_at":"${agoHours(50)}",
             "sender_id":"1","recipient_id":"14"},"unread":0}
        ],"next_cursor":null,"has_more":false}}
    """.trimIndent()

    /** Fixes iOS bug #3/#28: every DM row carries explicit `sender_id` and `recipient_id`. */
    private fun dmThreadJson(peerId: String): String {
        val peer = peerId.ifBlank { "2" }
        return """
            {"data":{"items":[
              {"id":"401","sender_id":"$peer","recipient_id":"1",
               "body":"morning! did you see the new build?","created_at":"${agoMinutes(16)}"},
              {"id":"402","sender_id":"1","recipient_id":"$peer",
               "body":"just opened it","created_at":"${agoMinutes(15)}"},
              {"id":"403","sender_id":"$peer","recipient_id":"1",
               "body":"the glass tab bar is so smooth","created_at":"${agoMinutes(13)}"},
              {"id":"404","sender_id":"1","recipient_id":"$peer",
               "body":"ikr — took forever to get right","created_at":"${agoMinutes(12)}"},
              {"id":"405","sender_id":"$peer","recipient_id":"1",
               "body":"okay the liquid glass redesign is gorgeous","created_at":"${agoMinutes(8)}"},
              {"id":"406","sender_id":"1","recipient_id":"$peer",
               "body":"right?? it finally feels native","created_at":"${agoMinutes(7)}"},
              {"id":"407","sender_id":"1","recipient_id":"$peer",
               "body":"sending you a TestFlight link in a sec","created_at":"${agoMinutes(3)}"},
              {"id":"408","sender_id":"$peer","recipient_id":"1",
               "body":"you're the best","created_at":"${agoSeconds(60)}"}
            ],"next_cursor":null,"has_more":false}}
        """.trimIndent()
    }

    private fun plusStatusJson(): String =
        """{"data":{"plus_active":false,"apple_available":true,"plan":null,"state":null,"provider":null}}"""

    private fun settingsJson(): String = """
        {"data":{
          "user":{"id":"1","username":"maya","display_name":"Maya Adeyemi","email":"maya@onvo.me",
            "email_verified":true,"is_verified":true,"plus_active":false,"bio":"Designer & builder."},
          "preferences":{"privacy_status":"public","safety":{"profanity_filter":true},
            "inbox":{},"notifications":{},"og":{"accent":"#6D3DF5","tagline":"Ask me anything"}},
          "links":[{"id":"1","type":"ig","url":"https://instagram.com/maya"}]
        }}
    """.trimIndent()

    private fun schedulesJson(): String = """
        {"data":[
          {"id":"31","type":"quiet_hours","starts_at":"22:30:00","ends_at":"06:15:00"}
        ]}
    """.trimIndent()

    private fun devicesJson(): String = """
        {"data":[
          {"id":"dev-1","platform":"ios","device_model":"iPhone 16 Pro",
           "last_seen_at":"${agoMinutes(1)}","is_current":true}
        ]}
    """.trimIndent()

    private fun spotifySearchJson(): String = """
        {"data":[
          {"id":"track-1","title":"Midnight City","artist":"M83","image_url":"${avatar("noah")}","duration_ms":243000}
        ]}
    """.trimIndent()

    private fun moviesSearchJson(): String = """
        {"data":[
          {"id":"movie-1","kind":"movie","title":"Interstellar","year":2014,"poster_url":"${avatar("lina")}"}
        ]}
    """.trimIndent()

    private fun emptyArrayJson(): String =
        """{"data":[],"meta":{"cursor":null,"has_more":false}}"""
}
