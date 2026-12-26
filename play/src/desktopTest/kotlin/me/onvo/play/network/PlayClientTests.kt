package me.onvo.play.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import me.onvo.play.bundles.assertPlayError
import me.onvo.play.bundles.eventually
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.json.RawJSON
import me.onvo.play.network.ScriptedTransport.Answer
import me.onvo.play.network.ScriptedTransport.Companion.data
import me.onvo.play.network.ScriptedTransport.Companion.refusal

class PlayClientTests {
    private val revision = "308996c1-67b6-487a-bed3-f2bc676182c1"

    // Grants

    @Test
    fun aMemberExchangesTheAccountTokenOnce() = runBlocking {
        val play = PlayHarness()
        List(2) { async { play.client.rooms() } }.forEach { it.await() }
        play.client.rooms()
        val exchange = play.transport.requests("account").single()
        assertEquals("Bearer account-1", exchange.headers["Authorization"])
        assertEquals("""{"version":4}""", exchange.body)
        assertEquals(List(3) { "Bearer grant" }, play.transport.requests("rooms").map { it.headers["Authorization"] })
        assertFalse(
            "grant" in
                play.transport.requests
                    .toString()
                    .replace("play/test/", ""),
            "Grants stay out of logs",
        )
    }

    @Test
    fun aGuestNeverSendsAToken() = runBlocking {
        val play = PlayHarness(session = null, version = null)
        play.client.rooms()
        assertEquals(listOf("guest", "rooms"), play.transport.paths)
        assertNull(play.transport.requests[0].headers["Authorization"])
        assertEquals("{}", play.transport.requests[0].body)
        assertFalse(play.client.hasAccount)
        assertNull(play.client.accountDocuments)
        assertPlayError("account_required") { play.client.me() }
        Unit
    }

    @Test
    fun aRefusedTokenIsRefreshedOnce() = runBlocking {
        val play = PlayHarness()
        play.transport.on("account", refusal(401, "unauthorized"), data("""{"token":"grant"}""", 201))
        play.client.rooms()
        assertEquals(
            listOf("Bearer account-1", "Bearer account-2"),
            play.transport.requests("account").map { it.headers["Authorization"] },
        )

        val refused = PlayHarness()
        refused.transport.on("account", refusal(401, "unauthorized"))
        assertEquals(PlayError("unauthorized", status = 401), assertPlayError("unauthorized") { refused.client.rooms() })
        assertEquals(listOf("account", "account"), refused.transport.paths)
        assertEquals(1, refused.identity.refreshes)
    }

    @Test
    fun aMissingTokenIsRestoredFirst() = runBlocking {
        val play = PlayHarness(identity = TestIdentity(token = null))
        play.client.rooms()
        assertEquals("Bearer account-2", play.transport.requests[0].headers["Authorization"])

        val empty = PlayHarness(identity = TestIdentity(token = null, refreshed = null))
        assertPlayError("account_required") { empty.client.rooms() }
        assertEquals(emptyList(), empty.transport.requests)
    }

    @Test
    fun aStaleGrantIsReplacedOnce() = runBlocking {
        for (code in listOf("invalid_grant", "unauthorized")) {
            val play = PlayHarness()
            play.transport.on("rooms", refusal(401, code), data("[]"))
            play.client.rooms()
            assertEquals(listOf("account", "rooms", "account", "rooms"), play.transport.paths)

            play.transport.on("rooms", refusal(401, code))
            assertPlayError(code) { play.client.rooms() }
            assertEquals(4, play.transport.requests("rooms").size)
        }
    }

    @Test
    fun aLateRefusalKeepsTheNewerGrant() = runBlocking {
        val play = PlayHarness()
        val release = OneShot<Unit>()
        play.transport.on("benefits", Answer.Held(release, refusal(401, "invalid_grant")), refusal(403, "over"))
        play.transport.on("rooms", refusal(401, "invalid_grant"), data("[]"))
        val slow = async { assertPlayError("over") { play.client.benefits() } }
        eventually { play.transport.requests("benefits").isNotEmpty() }
        play.client.rooms()
        assertEquals(2, play.transport.requests("account").size)
        release.resolve(Unit)
        slow.await()
        assertEquals(2, play.transport.requests("account").size)
    }

    @Test
    fun otherRefusalsAreNotRepeated() = runBlocking {
        val play = PlayHarness()
        play.transport.on("rooms", refusal(403, "suspended"))
        assertEquals(403, assertPlayError("suspended") { play.client.rooms() }.status)
        assertEquals(listOf("account", "rooms"), play.transport.paths)
    }

    @Test
    fun aLimitOnTheGrantBlocksEveryCaller() = runBlocking {
        for ((session, kind) in listOf("s1" to "account", null to "guest")) {
            val play = PlayHarness(session)
            play.transport.on(kind, refusal(429, "rate_limited", """{"retryAfterMs":12000}"""), data("""{"token":"grant"}"""))
            val limited = PlayError("rate_limited", status = 429, retryAfter = 12.seconds)
            listOf(
                async { assertPlayError("rate_limited") { play.client.rooms() } },
                async { assertPlayError("rate_limited") { play.client.benefits() } },
            ).forEach { assertEquals(limited, it.await()) }
            play.time.advance(3.seconds)
            assertEquals(9.seconds, assertPlayError("rate_limited") { play.client.info("room") }.retryAfter)
            assertEquals(listOf(kind), play.transport.paths)
            play.time.advance(9.seconds)
            play.client.rooms()
            assertEquals(listOf(kind, kind, "rooms"), play.transport.paths)
        }
    }

    @Test
    fun anotherSignInEndsThePlayer() = runBlocking {
        val play = PlayHarness()
        play.identity.session = "s2"
        assertPlayError("session_changed") { play.client.rooms() }
        assertEquals(emptyList(), play.transport.requests)

        val guest = PlayHarness(session = null)
        guest.identity.session = "s1"
        assertPlayError("session_changed") { guest.client.rooms() }
        Unit
    }

    /** The answer belongs to somebody who has left. */
    @Test
    fun aLateAnswerOfTheOldAccountIsDropped() = runBlocking {
        val play = PlayHarness()
        val release = OneShot<Unit>()
        play.transport.on("me", Answer.Held(release, data("""{"id":"1","username":"you"}""")))
        val late = async { assertPlayError("session_changed") { play.client.me() } }
        eventually { play.transport.requests("me").isNotEmpty() }
        play.identity.session = "s2"
        release.resolve(Unit)
        late.await()
        Unit
    }

    @Test
    fun anImpatientCallerDoesNotStopTheSharedExchange() = runBlocking {
        val play = PlayHarness()
        val release = OneShot<Unit>()
        play.transport.on("account", Answer.Held(release, data("""{"token":"grant"}""", 201)))
        val impatient = async { play.client.rooms() }
        eventually { play.transport.paths == listOf("account") }
        val patient = async { play.client.rooms() }
        impatient.cancel()
        assertFailsWith<CancellationException> { impatient.await() }
        release.resolve(Unit)
        assertEquals(emptyList(), patient.await())
        assertEquals(listOf("account", "rooms"), play.transport.paths)
    }

    @Test
    fun aFailedExchangeNobodyWaitedForIsForgotten() = runBlocking {
        val play = PlayHarness()
        val release = OneShot<Unit>()
        play.transport.on("account", Answer.Held(release, Answer.Failure(PlayError.offline)), data("""{"token":"grant"}""", 201))
        val impatient = async { play.client.rooms() }
        eventually { play.transport.paths == listOf("account") }
        impatient.cancel()
        assertFailsWith<CancellationException> { impatient.await() }
        release.resolve(Unit)
        settle()
        play.client.rooms()
        assertEquals(listOf("account", "account", "rooms"), play.transport.paths)
    }

    @Test
    fun troubleOfTheAppItselfIsAnError() = runBlocking {
        val broken =
            object : PlayIdentity {
                override val guestPass = PassBox().pass()

                override suspend fun sessionID() = "s1"

                override suspend fun accessToken(): String? = throw java.io.IOException("Locked")

                override suspend fun refreshAccessToken(): String? = null
            }
        val play = PlayHarness()
        val environment = PlayEnvironment(play.transport, { _, _ -> error("No sockets here") }, play.time)
        val client = PlayClient(PlayGame(id = "test", title = "Test"), "https://test.invalid/v3", "s1", broken, environment)
        assertPlayError("service_unavailable") { client.rooms() }
        Unit
    }

    /** The room matters more than the name when the server is too old to know names. */
    @Test
    fun anOlderServerGetsTheRequestWithoutTheNickname() = runBlocking {
        val play = PlayHarness()
        for (path in listOf("join", "rooms")) play.transport.on(path, refusal(422, "validation_failed"), refusal(403, "full"))
        assertPlayError("full") { play.client.join("room", RoomJoinOptions(anonymous = true, guestName = "Mira")) }
        assertPlayError("full") { play.client.create(RoomOptions(anonymous = true, guestName = "Mira")) }
        for (path in listOf("join", "rooms")) {
            val bodies = play.transport.requests(path).map { it.body.orEmpty() }
            assertEquals(listOf(true, false), bodies.map { "Mira" in it }, path)
            assertEquals(listOf(true, true), bodies.map { "\"anonymous\":true" in it }, path)
        }

        // Without a name, or with one that is not allowed, there is nothing to try again.
        val cases =
            listOf(RoomJoinOptions(code = "x") to "validation_failed", RoomJoinOptions(guestName = "@") to "invalid_guest_name")
        for ((options, code) in cases) {
            val other = PlayHarness()
            other.transport.on("join", refusal(422, code))
            assertPlayError(code) { other.client.join("room", options) }
            assertEquals(1, other.transport.requests("join").size)
        }
    }

    // Answers

    @Test
    fun readsAnswers() = runBlocking {
        val play = PlayHarness()
        play.transport.on("me", data("""{"id":"1","username":"you","display_name":null,"avatar_url":null,"is_verified":true}"""))
        val maya = """{"id":"2","username":"maya","is_verified":false,"badges":["x"]}"""
        play.transport.on("people", data("""[{"seat":"a","profile":$maya}]"""))
        val rates = """{"playerHz":15,"roomHz":120,"playerEvents":20,"roomEvents":160}"""
        val limits = """"lifetimeSeconds":null,"prioritySeconds":0,"audioBitrate":0"""
        play.transport.on(
            "benefits",
            data("""{"tier":"free","hostedRooms":2,"playSessions":4,$limits,"rates":$rates,"voiceIncluded":false}"""),
        )
        val flags = """"listed":true,"requiresApproval":true,"requiresCode":false,"locked":false,"claimOwner":true"""
        val place = """"capacity":8,"creatorCountry":null,"allowedCountries":["DE"],"occupied":3,"playing":2"""
        play.transport.on("info", data("""{"id":"r","name":"Night",$place,$flags}"""))
        assertEquals(RoomPerson(id = "1", username = "you", isVerified = true), play.client.me())
        assertEquals(
            listOf("x"),
            play.client
                .people("0001aaaaaaaaaaaaaaaa")
                .first()
                .profile.badges,
        )
        assertNull(play.client.benefits().lifetimeSeconds)
        assertEquals(true, play.client.info("r").requiresApproval)
        assertEquals(
            "POST",
            play.transport.requests
                .last()
                .method,
        )
        assertEquals(
            "{}",
            play.transport.requests
                .last()
                .body,
        )
    }

    @Test
    fun checksRoomIDsBeforeAnyRequest() = runBlocking {
        val play = PlayHarness()
        for (room in listOf("", "a/b", "é", "a".repeat(65))) {
            assertPlayError("invalid_room", room) { play.client.info(room) }
            assertPlayError("invalid_room", room) { play.client.join(room, RoomJoinOptions()) }
        }
        assertPlayError("invalid_room") { play.client.people("room") }
        assertEquals(emptyList(), play.transport.requests)
    }

    @Test
    fun aPageFromAnIntermediaryIsAnUnavailableService() = runBlocking {
        val cases =
            listOf(
                Answer.Status(200, "<html>Sign in to Wi-Fi</html>") to PlayError("service_unavailable"),
                Answer.Status(502, "<html>Bad gateway</html>") to PlayError("service_unavailable", status = 502),
                Answer.Status(302, "") to PlayError("service_unavailable"),
                Answer.Status(200, "{}") to PlayError("service_unavailable"),
                data("""{"unexpected":1}""") to PlayError("service_unavailable"),
                Answer.Status(500, "{}") to PlayError("request_failed", status = 500),
                Answer.Failure(PlayError.offline) to PlayError.offline,
            )
        for ((answer, expected) in cases) {
            val play = PlayHarness()
            play.transport.on("rooms", answer)
            assertEquals(expected, assertPlayError(expected.code) { play.client.create(RoomOptions()) })
            assertEquals(1, play.transport.requests("rooms").size, "The outcome is unknown, so nothing is created twice")
        }
    }

    // Documents

    @Test
    fun accountDocuments() = runBlocking {
        val play = PlayHarness()
        val documents = assertNotNull(play.client.accountDocuments)
        val meta = """"key":"slot","revision":"$revision","bytes":9,"updated_at":"2026-12-24T21:56:35.513Z""""
        play.transport.on("storage", data("""{"items":[{$meta}]}"""))
        play.transport.on(
            "slot",
            data("""{"document":{$meta,"value":{"b":1.0,"a":null}}}"""),
            data("""{"document":null}"""),
            data("""{$meta}"""),
            data("""{"ok":true}"""),
            refusal(409, "conflict"),
        )
        assertEquals(listOf(revision), documents.list().map { it.revision })
        assertEquals("""{"b":1.0,"a":null}""", documents.get("slot")?.value?.text)
        assertNull(documents.get("slot"))
        documents.set("slot", RawJSON.trusted("[1]"), revision = null)
        documents.delete("slot", revision)
        assertEquals(409, assertPlayError("conflict") { documents.set("slot", RawJSON.Null, revision) }.status)
        val writes = play.transport.requests("slot").takeLast(3)
        assertEquals(listOf("PUT", "DELETE", "PUT"), writes.map { it.method })
        val bodies =
            listOf("""{"value":[1],"revision":null}""", """{"revision":"$revision"}""", """{"value":null,"revision":"$revision"}""")
        assertEquals(bodies, writes.map { it.body })
    }

    @Test
    fun aStoredNullIsADocument() = runBlocking {
        val play = PlayHarness()
        play.transport.on("slot", data("""{"document":{"key":"slot","revision":"r","bytes":4,"updated_at":"","value":null}}"""))
        assertEquals(
            RawJSON.Null,
            play.client.accountDocuments
                ?.get("slot")
                ?.value,
        )
    }

    @Test
    fun documentsAreCheckedBeforeAnyRequest() = runBlocking {
        val play = PlayHarness()
        val documents = assertNotNull(play.client.accountDocuments)
        val large = RawJSON.of("a".repeat(DocumentRules.maxDocumentBytes))
        assertPlayError("validation_failed") { documents.get("../me") }
        assertPlayError("validation_failed") { documents.set("slot", RawJSON.Null, revision = "old") }
        assertPlayError("validation_failed") { documents.set("slot", large, revision = null) }
        assertPlayError("validation_failed") { documents.delete("slot", revision = "") }
        assertEquals(emptyList(), play.transport.requests)
    }

    @Test
    fun sharedDocumentsNeedNoGrantAndAreReadOnly() = runBlocking {
        val play = PlayHarness(session = null)
        play.transport.on("shared", data("""{"items":[]}"""))
        val documents = assertNotNull(play.client.sharedDocuments)
        documents.list()
        val request = play.transport.requests.single()
        assertEquals("https://test.invalid/v3/games/test/shared", request.url)
        assertNull(request.headers["Authorization"])
        assertPlayError("forbidden") { documents.set("a", RawJSON.Null, revision = null) }
        Unit
    }

    @Test
    fun aPreviewStaysAwayFromPublishedData() {
        val play = PlayHarness(preview = true)
        assertNull(play.client.accountDocuments)
        assertNull(play.client.sharedDocuments)
    }
}
