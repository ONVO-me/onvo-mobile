package me.onvo.data

import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.data.account.LoginTokens
import me.onvo.data.account.SettingsStore
import me.onvo.data.build.BuildRepositoryImpl
import me.onvo.data.build.BuilderRepositoryImpl
import me.onvo.data.build.MindwireChatClientImpl
import me.onvo.data.build.PlanKeeper
import me.onvo.data.build.parseStagedVersion
import me.onvo.data.membership.MembershipRepositoryImpl
import me.onvo.data.people.profile
import me.onvo.data.settings.KvStore
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.build.BuildMachine
import me.onvo.domain.build.BuildSession
import me.onvo.domain.build.CreatorEngagement
import me.onvo.domain.build.CreatorReport
import me.onvo.domain.build.MindwireEvent
import me.onvo.domain.build.MindwireInteractionReply
import me.onvo.domain.build.MindwireTurnOptions
import me.onvo.domain.build.needsBuilder
import me.onvo.domain.membership.AppleReceipt
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.GuestAccountResult
import me.onvo.domain.membership.MembershipMath
import me.onvo.domain.membership.MembershipPlan
import me.onvo.domain.membership.MembershipRules
import me.onvo.domain.membership.MembershipStatus
import me.onvo.platform.billing.billingAccountTokenUuid

class ParityWave2ProtocolTest {
    @Test
    fun `creator engagement decodes audience geography, devices, rooms, and 404 fallback`() = runTest {
        val srv =
            server { req ->
                when {
                    req.url.encodedPath.endsWith("creator/analytics/engagement") && req.url.parameters["game"] == "missing" ->
                        json("""{"error":{"code":"not_found","message":"Not found"}}""", status = 404)
                    req.url.encodedPath.endsWith("creator/analytics/engagement") ->
                        json(
                            """
                            {
                              "data": {
                                "sessions": 140,
                                "countries": [
                                  { "country": "US", "players": 85, "starts": 120, "returning": 30, "seconds": 4000, "withTime": 90 },
                                  { "country": "EG", "players": 12, "starts": 20 }
                                ],
                                "regions": [
                                  { "area": "019", "players": 90 },
                                  { "area": "999", "players": 50 },
                                  { "area": "142", "players": 10 }
                                ],
                                "devices": [
                                  { "family": "os", "name": "iOS", "starts": 120 }
                                ],
                                "rooms": {
                                  "created": 18, "joins": 54, "spectators": 8, "playerSeconds": 7200
                                },
                                "storage": { "read": 310, "wrote": 90, "both": 65 },
                                "invites": [{ "channel": "direct", "sent": 40, "interested": 25, "joined": 20 }],
                                "performance": {
                                  "samples": 50, "downloadMs": 420, "verifyMs": 80, "mountMs": 140, "archiveBytes": 420000
                                },
                                "milestones": [{ "slot": 1, "started": 100, "completed": 64 }],
                                "releases": [{ "version": 2, "guests": 20, "free": 60, "plus": 25, "creators": 5 }],
                                "hourly": [{ "at": 1767000000, "players": 22, "attempts": 35, "errors": 0 }]
                              }
                            }
                            """.trimIndent(),
                        )
                    else -> json("""{"data":{}}""")
                }
            }
        srv.signIn()
        val repo = BuildRepositoryImpl(srv.api, plans = PlanKeeper(null, Dispatchers.Unconfined, { null }), scope = backgroundScope)

        val ok = repo.engagement(game = "g1", period = CreatorReport.Period.Month)
        val eng = assertNotNull((ok as AppResult.Success).value)
        assertTrue(eng.hasActivity)
        assertEquals(1, eng.countries.orEmpty().count { it.visible })
        assertEquals("US", eng.countries.orEmpty().first { it.visible }.country)
        assertEquals(1, eng.regions.orEmpty().count { it.visible })
        assertEquals("019", eng.regions.orEmpty().first { it.visible }.area)
        assertEquals(18, eng.rooms?.created)
        assertEquals(420, eng.performance?.downloadMs)
        assertEquals(CreatorEngagement.MINIMUM_AUDIENCE, 20)

        val fallback = repo.engagement(game = "missing", period = CreatorReport.Period.Week)
        assertIs<AppResult.Success<CreatorEngagement?>>(fallback)
        assertNull(fallback.value)
    }

    @Test
    fun `guest plus math, rules, and apple guest account endpoint match c29499e7`() = runTest {
        val guest = MembershipMath.guestToken()
        assertTrue(MembershipMath.isGuest(guest))
        assertEquals(guest.uppercase(), billingAccountTokenUuid(guest))
        assertEquals("00000000-0000-0000-0000-00000000002a", MembershipMath.accountToken("42"))
        assertFalse(MembershipMath.isGuest(MembershipMath.accountToken("42")))

        val savings = assertNotNull(MembershipMath.yearlySavings(monthly = 6.0, annual = 60.0))
        assertEquals(17, savings.percent)

        val now = Instant.fromEpochSeconds(1_767_000_000)
        val memberUuid = "00000000-0000-0000-0000-00000000002a"
        val otherUuid = "00000000-0000-0000-0000-000000000099"
        val guestReceipt =
            AppleReceipt(
                id = 101UL,
                plan = MembershipPlan.PlusAnnual,
                buyer = guest,
                expires = now + 30.days,
                ended = false,
                store = AppleReceipt.Store.Production,
            )
        val freeStatus =
            MembershipStatus(
                plusActive = false,
                appleAvailable = true,
                applePlans = listOf("plus_monthly", "plus_annual"),
            )
        // Active guest purchase links instead of double-charging.
        assertEquals(
            MembershipRules.Gate.Link,
            MembershipRules.gate(MembershipPlan.PlusAnnual, freeStatus, listOf(guestReceipt), member = memberUuid, now = now),
        )
        // Active guest purchase may be sent by the signing-in member.
        assertEquals(
            MembershipRules.Handling.Send,
            MembershipRules.handling(guestReceipt, status = null, accepted = emptySet(), member = memberUuid, now = now),
        )
        // Another member's receipt is left alone.
        assertEquals(
            MembershipRules.Handling.Leave,
            MembershipRules.handling(guestReceipt.copy(buyer = otherUuid), status = null, accepted = emptySet(), member = memberUuid, now = now),
        )

        var callCount = 0
        val srv =
            server { req ->
                callCount += 1
                if (req.url.encodedPath.endsWith("subscriptions/apple/account") && callCount == 1) {
                    json("""{"data":{"access_token":"acc-guest","refresh_token":"ref-guest","vuse":"v1"}}""")
                } else {
                    json("""{"error":{"code":"conflict","message":"Account has login"}}""", status = 409)
                }
            }
        val tokens = LoginTokens(srv.storage)
        val repo = MembershipRepositoryImpl(srv.api, scope = backgroundScope, tokens = tokens)
        assertEquals(GuestAccountResult.Opened, repo.openGuestAccount("jws-token-1"))
        assertEquals("acc-guest", tokens.access)
        assertEquals(GuestAccountResult.HasLogin, repo.openGuestAccount("jws-token-2"))
    }

    @Test
    fun `profile language parses override and sends explicit null when cleared`() = runTest {
        val postedBodies = mutableListOf<String>()
        val srv =
            server { req ->
                when {
                    req.url.encodedPath.endsWith("settings/profile") -> {
                        postedBodies += req.text()
                        json("""{"data":{"ok":true}}""")
                    }
                    req.url.encodedPath.endsWith("settings") ->
                        json(
                            """
                            {
                              "data": {
                                "user": {
                                  "id": "42",
                                  "username": "hydra",
                                  "profile_language": "ar"
                                },
                                "profile_looks": [
                                  {
                                    "skin": "classic",
                                    "name": { "en": "Classic", "ar": "كلاسيكي" },
                                    "about": { "en": "Clean card", "ar": "بطاقة بسيطة" },
                                    "image": { "url": "https://cdn.onvo.me/looks/classic.png", "width": 400, "height": 500 }
                                  },
                                  {
                                    "skin": "future_unknown_skin",
                                    "name": { "en": "Unknown", "ar": "غير معروف" },
                                    "about": { "en": "Skipped", "ar": "تخطي" },
                                    "image": { "url": "https://cdn.onvo.me/looks/unknown.png", "width": 400, "height": 500 }
                                  }
                                ],
                                "preferences": { "language": "en" }
                              }
                            }
                            """.trimIndent(),
                        )
                    req.url.encodedPath.contains("users/hydra") ->
                        json("""{"data":{"id":"42","username":"hydra","profile_language":"ja"}}""")
                    else -> json("""{"data":{}}""")
                }
            }
        srv.signIn()
        val store = SettingsStore(srv.api, KvStore(com.russhwolf.settings.MapSettings()), LoginTokens(srv.storage), backgroundScope)
        val loaded = (store.load(force = true) as AppResult.Success).value
        assertEquals("ar", loaded.profileLanguage)
        // 4.0.1 ProfileSkin is open/server-driven so future skins are accepted without an app update.
        assertEquals(2, loaded.looks.size)
        assertEquals("Classic", loaded.looks.first().name("en"))
        assertEquals("كلاسيكي", loaded.looks.first().name("ar"))
        assertEquals("future_unknown_skin", loaded.looks.last().skin.wire)
        assertEquals(0.8f, loaded.looks.first().ratio)

        assertIs<AppResult.Success<*>>(store.updateProfile(ProfileUpdate(profileLanguage = "fr")))
        assertTrue(postedBodies.last().contains(""""profile_language":"fr""""))

        assertIs<AppResult.Success<*>>(store.updateProfile(ProfileUpdate(clearProfileLanguage = true)))
        assertTrue(postedBodies.last().contains(""""profile_language":null"""))

        val profileRes = srv.api.get("users/hydra") { it.profile() }
        assertEquals("ja", (profileRes as AppResult.Success).value.profileLanguage)
    }

    @Test
    fun `mindwire builder repository and relay SSE stream match wire protocol`() = runTest {
        val ssePayload =
            listOf(
                """data: {"type":"thinking","sequence":1,"itemId":"t1","delta":"Planning mechanics..."}""",
                "",
                """data: {"type":"tool_use","sequence":2,"itemId":"c1","tool":{"id":"c1","name":"mcp__onvo__games_stage","status":"running"}}""",
                "",
                """data: {"type":"tool_result","sequence":3,"itemId":"c1","tool":{"id":"c1","name":"mcp__onvo__games_stage","status":"completed","output":"{\"game\":\"space-dash\",\"version\":2,\"title\":\"Space Dash\",\"sha256\":\"abc123\",\"images\":[\"https://cdn.onvo.me/cover.png\"]}"}}""",
                "",
                """data: {"type":"text","sequence":4,"itemId":"m1","delta":"Version 2 is ready!"}""",
                "",
                """data: {"type":"result","sequence":5,"text":"Version 2 is ready!"}""",
                "",
            ).joinToString("\n")

        val srv =
            server { req ->
                val path = req.url.encodedPath
                when {
                    path.endsWith("build/machine") ->
                        json("""{"data":{"state":"ready","agent":"codex","connected":true,"agents":[{"id":"codex","name":"Codex"},{"id":"claude-code","name":"Claude Code"}]}}""")
                    path.endsWith("build/sessions") && req.method.value == "POST" ->
                        json(
                            """{"error":{"code":"conflict","message":"Connect AI first","details":{"reason":"connect"}}}""",
                            status = 409,
                        )
                    path.endsWith("build/sessions") ->
                        json(
                            """{"data":{"items":[{"id":"11111111-1111-1111-1111-111111111111","title":"Space Dash","game":"space-dash","version":2,"state":"ready","agent":"codex","updated_at":"2026-12-29T12:00:00Z"}]}}""",
                        )
                    path.endsWith("/agent/agent") ->
                        json("""{"version":"0.1.66","agentType":"codex","name":"Codex","configured":true,"capabilities":{"cancel":true,"respond":true,"models":true,"setModel":true}}""")
                    path.endsWith("/agent/models") ->
                        json("""[{"id":"gpt-5.3-codex","label":"GPT-5.3 Codex","default":true,"fast":true,"reasoningEfforts":[{"value":"high","label":"High"}],"defaultReasoningEffort":"high"}]""")
                    path.contains("/chats/") && path.endsWith("/run") ->
                        json("""{"message":"Not found"}""", status = 404)
                    path.endsWith("/agent/turns") ->
                        json("""{"id":"run-1","chatId":"11111111-1111-1111-1111-111111111111","status":"running","model":"gpt-5.3-codex"}""")
                    path.endsWith("/agent/runs/run-1/stream") ->
                        respond(
                            content = ssePayload,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Text.EventStream.toString()),
                        )
                    path.endsWith("/agent/runs/run-1/respond") ->
                        json("""{"ok":true}""")
                    else -> json("""{"data":{}}""")
                }
            }
        srv.signIn()
        val builderRepo = BuilderRepositoryImpl(srv.api)
        val machine = (builderRepo.machine() as AppResult.Success).value
        assertEquals(BuildMachine.State.Ready, machine.state)
        assertEquals("Codex", machine.name)

        val sessions = (builderRepo.sessions() as AppResult.Success).value
        assertEquals(1, sessions.size)
        assertEquals(BuildSession.State.Ready, sessions.first().state)

        val needConnect = builderRepo.createSession("Test idea")
        assertIs<AppResult.Failure<*>>(needConnect)
        assertTrue(needConnect.error.needsBuilder)

        val client = MindwireChatClientImpl(srv.http)
        val sid = "11111111-1111-1111-1111-111111111111"
        val info = (client.agentInfo(sid) as AppResult.Success).value
        assertEquals("0.1.66", info.version)
        assertTrue(info.capabilities.setModel)

        val models = (client.models(sid) as AppResult.Success).value
        assertEquals("gpt-5.3-codex", models.first().id)
        assertNull((client.activeRun(sid) as AppResult.Success).value)

        val run = (client.startTurn(sid, "Build space dash", "req-1", options = MindwireTurnOptions(model = "gpt-5.3-codex", reasoningEffort = "high", fast = true)) as AppResult.Success).value
        assertEquals("run-1", run.id)

        val events = client.stream(sid, "run-1").toList()
        assertEquals(5, events.size)
        assertEquals(MindwireEvent.Type.Thinking, events[0].type)
        assertEquals(MindwireEvent.Type.ToolResult, events[2].type)
        val staged = assertNotNull(parseStagedVersion(events[2].tool?.output))
        assertEquals("space-dash", staged.game)
        assertEquals(2, staged.version)
        assertEquals(MindwireEvent.Type.Result, events[4].type)

        assertIs<AppResult.Success<*>>(client.respond(sid, "run-1", MindwireInteractionReply.Approve("int-1", approved = true)))
    }
}
