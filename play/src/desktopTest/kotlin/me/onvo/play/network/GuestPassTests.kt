package me.onvo.play.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import me.onvo.play.bundles.assertPlayError
import me.onvo.play.bundles.eventually
import me.onvo.play.contract.PlayError
import me.onvo.play.network.ScriptedTransport.Answer
import me.onvo.play.network.ScriptedTransport.Companion.data
import me.onvo.play.network.ScriptedTransport.Companion.refusal

/** The cookie by which the service knows a guest. */
class GuestPassTests {
    private fun grant(cookie: String?) = data("""{"token":"guest-grant"}""", 201, setCookie = cookie)

    /** Written the way the service writes it. */
    private fun cookie(
        value: String,
        maxAge: Int = 7_776_000,
    ) = "onvo_play_guest=$value; Max-Age=$maxAge; Path=/v3/play; HttpOnly; Secure; SameSite=Strict"

    /** One run of the app with one open game. */
    private fun player(
        pass: GuestPass,
        answer: Answer,
        session: String? = null,
    ) = PlayHarness(session, TestIdentity(session, guestPass = pass)).also { it.transport.on("guest", answer) }

    private fun cookies(play: PlayHarness) = play.transport.requests("guest").map { it.headers["Cookie"] }

    @Test
    fun everyGameAndEveryStartShowsTheSameGuest() = runBlocking {
        val box = PassBox()
        val first = player(box.pass(), grant(cookie("a.b%2Bc%3D")))
        first.client.rooms()
        assertEquals(listOf<String?>(null), cookies(first))

        val second = player(box.pass(), grant(cookie("a.b%2Bc%3D")))
        second.client.rooms()
        assertEquals(listOf<String?>("onvo_play_guest=a.b%2Bc%3D"), cookies(second), "Sent back exactly as it came")
    }

    @Test
    fun onlyTheGrantIsAskedForWithThePass() = runBlocking {
        val box = PassBox()
        val play = player(box.pass(), grant(cookie("a")))
        // Even an answer of another route can not replace the pass.
        play.transport.on("rooms", data("[]", setCookie = cookie("other")))
        play.client.rooms()
        val again = player(box.pass(), grant(null))
        again.client.rooms()
        again.transport.on("shared", data("""{"items":[]}"""))
        again.client.sharedDocuments?.list()
        assertEquals(listOf<String?>("onvo_play_guest=a"), cookies(again))
        val others = again.transport.requests.filter { !it.url.endsWith("/guest") }
        assertEquals(2, others.size)
        assertTrue(others.all { it.headers["Cookie"] == null })
    }

    @Test
    fun aMemberNeverShowsThePass() = runBlocking {
        val box = PassBox()
        player(box.pass(), grant(cookie("a"))).client.rooms()
        val member = player(box.pass(), grant(null), session = "s1")
        member.transport.on("account", data("""{"token":"grant"}""", 201, setCookie = cookie("other")))
        member.client.rooms()
        assertTrue(member.transport.requests.all { it.headers["Cookie"] == null })

        // Signed out again, it is the guest from before.
        val guest = player(box.pass(), grant(null))
        guest.client.rooms()
        assertEquals(listOf<String?>("onvo_play_guest=a"), cookies(guest))
    }

    @Test
    fun theServiceCanReplaceThePass() = runBlocking {
        val box = PassBox()
        for ((sent, answer) in listOf(null to "a", "a" to "b", "b" to "b")) {
            val header = "edge=1; Expires=Thu, 01 Jan 2026 00:00:00 GMT; Path=/, ${cookie(answer)}, last=2; Max-Age=0"
            val play = player(box.pass(), grant(header))
            play.client.rooms()
            assertEquals(listOf(sent?.let { "onvo_play_guest=$it" }), cookies(play))
        }
    }

    @Test
    fun aRefusalCanCarryThePass() = runBlocking {
        val box = PassBox()
        val play = player(box.pass(), refusal(403, "suspended", setCookie = cookie("a")))
        assertPlayError("suspended") { play.client.rooms() }
        val again = player(box.pass(), grant(null))
        again.client.rooms()
        assertEquals(listOf<String?>("onvo_play_guest=a"), cookies(again))
    }

    @Test
    fun thePassEndsWhenTheServiceSaysSo() = runBlocking {
        val box = PassBox()
        player(box.pass(), grant(cookie("a", maxAge = 3600))).client.rooms()
        val inTime = player(box.pass { System.currentTimeMillis() + 3_000_000 }, grant(null))
        inTime.client.rooms()
        assertEquals(listOf<String?>("onvo_play_guest=a"), cookies(inTime))
        val late = player(box.pass { System.currentTimeMillis() + 4_000_000 }, grant(null))
        late.client.rooms()
        assertEquals(listOf<String?>(null), cookies(late))

        player(box.pass(), grant(cookie("a", maxAge = 0))).client.rooms()
        assertNull(box.text, "Taken back")
    }

    @Test
    fun aPassThatCanNotBeSavedLastsUntilTheAppEnds() = runBlocking {
        val pass = GuestPass(load = { null }, save = {})
        for (sent in listOf(null, "onvo_play_guest=a")) {
            val play = player(pass, grant(cookie("a")))
            play.client.rooms()
            assertEquals(listOf(sent), cookies(play))
        }
    }

    @Test
    fun damagedTextDoesNotStopAGuest() = runBlocking {
        val box = PassBox("{")
        val first = player(box.pass(), grant("onvo_play_guest=a; Max-Age=nan"))
        first.client.rooms()
        assertEquals(listOf<String?>(null), cookies(first), "What was saved can not be read")
        val second = player(box.pass(), grant(null))
        second.client.rooms()
        assertEquals(listOf<String?>("onvo_play_guest=a"), cookies(second), "An age that is no number does not count")
    }

    @Test
    fun aValueThatCanNotBeSentIsNotKept() = runBlocking {
        val box = PassBox()
        player(box.pass(), grant(cookie("a"))).client.rooms()
        player(box.pass(), grant(cookie("\u00e9 b"))).client.rooms()
        val next = player(box.pass(), grant(null))
        next.client.rooms()
        assertEquals(listOf<String?>(null), cookies(next))
    }

    @Test
    fun twoFirstGamesMakeOneGuest() = runBlocking {
        val pass = PassBox().pass()
        val release = OneShot<Unit>()
        val slow = player(pass, Answer.Held(release, Answer.Failure(PlayError.offline)))
        val others = List(2) { player(pass, grant(cookie("a"))) }
        val first = async { assertPlayError("offline") { slow.client.rooms() } }
        eventually { slow.transport.requests.isNotEmpty() }
        val waiting = others.map { async { it.client.rooms() } }
        settle()
        assertTrue(others.all { it.transport.requests.isEmpty() })

        // The first one got nothing. Exactly one of the others takes its turn.
        release.resolve(Unit)
        first.await()
        waiting.forEach { it.await() }
        assertEquals(setOf(null, "onvo_play_guest=a"), others.flatMap(::cookies).toSet())
        assertEquals(2, others.flatMap(::cookies).size)
    }
}
