package me.onvo.play.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomWait
import me.onvo.play.room.ScriptedTransport.Companion.data
import me.onvo.play.room.ScriptedTransport.Companion.refusal

class RoomAdmissionTests {
    private val create = RoomAdmission.Door.Create

    private fun ScriptedSocket.tickets() = sent.count { """"type":"auth"""" in it }

    private fun TestScope.play() = Harness(this)

    // Waiting for a ticket

    @Test
    fun waitsInLineToCreateARoom() = runTest {
        val play = play()
        play.time.dice = 0.5
        play.transport.on(
            "rooms",
            refusal(429, "room_queued", """{"position":3,"retryAfterMs":2000}"""),
            refusal(429, "room_queued", """{"position":1,"retryAfterMs":10}"""),
            refusal(429, "room_queued", """{"position":1,"retryAfterMs":99000}"""),
            data(Sample.ticket()),
        )
        val room = play.enter(create, """{"name":"Mine"}""")
        assertEquals(Sample.ROOM, room.id)
        assertEquals(listOf<RoomWait>(RoomWait.Queue(3), RoomWait.Queue(1), RoomWait.Queue(1)), play.progress)
        // At least one second and at most fifteen, plus up to a quarter so that clients spread out.
        assertEquals(listOf(0L, 2125L, 3250L, 18_375L), play.transport.moments("rooms"))
        assertEquals(
            """{"name":"Mine"}""",
            play.transport
                .requests("rooms")
                .last()
                .body,
        )
        assertEquals(emptyList(), play.transport.requests("cancel"))
    }

    @Test
    fun givingUpFreesThePlaceInLine() = runTest {
        val play = play()
        play.transport.on("rooms", refusal(429, "room_queued", """{"position":3,"retryAfterMs":2000}"""))
        play.transport.on("cancel", data("""{"ok":true}"""))
        val entry = launch { play.enter(create) }
        runCurrent()
        entry.cancelAndJoin()
        runCurrent()
        assertEquals(
            "https://test.invalid/v3/play/test/queue/cancel",
            play.transport.requests
                .last()
                .url,
        )
        assertEquals(
            "Bearer grant",
            play.transport.requests
                .last()
                .headers["Authorization"],
        )
    }

    @Test
    fun waitsForCapacityOnlyToJoin() = runTest {
        val play = play()
        val busy = refusal(429, "connection_capacity", """{"retryAfterMs":1000}""")
        play.transport.on("join", busy, data(Sample.ticket()))
        play.join("""{"code":"abcd"}""")
        assertEquals(listOf<RoomWait>(RoomWait.Capacity), play.progress)
        assertEquals(listOf<String?>("""{"code":"abcd"}""", """{"code":"abcd"}"""), play.transport.requests("join").map { it.body })

        play.transport.on("rooms", busy)
        val error = assertFailsWith<PlayError> { play.enter(create) }
        assertEquals(PlayError("connection_capacity", status = 429, retryAfter = 1.seconds), error)
        play.transport.on("join", refusal(409, "full"))
        assertRefused("full") { play.join() }
    }

    @Test
    fun cancellingACapacityWaitIsQuiet() = runTest {
        val play = play()
        play.transport.on("join", refusal(429, "connection_capacity", """{"retryAfterMs":1000}"""))
        val entry = launch { play.join() }
        runCurrent()
        entry.cancelAndJoin()
        advanceTimeBy(5000)
        assertEquals(1, play.transport.requests.size)
    }

    // The ticket

    @Test
    fun authenticatesWithTheTicketInTheFirstFrame() = runTest {
        val play = play()
        play.transport.on("join", data(Sample.ticket("secret", ""","motion":1,"socketUrl":"wss://edge.invalid/v3/play/socket"""")))
        val room = play.join()
        val socket = play.dialer.sockets.single()
        assertEquals("wss://edge.invalid/v3/play/socket", socket.url)
        assertEquals("onvo.v1.0001", socket.subprotocol)
        assertEquals(listOf("""{"v":1,"type":"auth","ticket":"secret","motion":1}"""), socket.sent)
        val snapshot = room.snapshot()
        assertEquals(connected, snapshot.status)
        assertEquals(Sample.ME, snapshot.selfID)
        assertEquals("""{"b":1.0,"a":[]}""", snapshot.state.text)
    }

    @Test
    fun anUnsafeSocketAddressNeverGetsTheTicket() = runTest {
        val play = play()
        play.transport.on("join", data(Sample.ticket("secret", ""","socketUrl":"ws://edge.invalid/v3/play/socket"""")))
        assertRefused("invalid_endpoint") { play.join() }
        assertEquals(0, play.dialer.sockets.size)
    }

    @Test
    fun aFailedUpgradeKeepsTheTicket() = runTest {
        val play = play()
        play.dialer.on(ScriptedDialer.refuseUpgrade, ScriptedDialer.refuseUpgrade, ScriptedDialer.welcome())
        play.time.dice = 0.5
        play.join()
        assertEquals(225L + 375L, currentTime)
        assertEquals(listOf(0, 0, 1), play.dialer.sockets.map { it.tickets() })
        assertEquals(1, play.transport.requests("join").size)
    }

    @Test
    fun threeFailedUpgradesAreEnough() = runTest {
        val play = play()
        play.dialer.on(ScriptedDialer.refuseUpgrade)
        assertRefused("connection_lost") { play.join() }
        assertEquals(3, play.dialer.sockets.size)
    }

    @Test
    fun upgradesShareFiveSeconds() = runTest {
        val play = play()
        play.dialer.on({ socket ->
            backgroundScope.launch {
                kotlinx.coroutines.delay(4900)
                socket.drop()
            }
        })
        assertRefused("timeout") { play.join() }
        assertEquals(1, play.dialer.sockets.size)
        assertEquals(4900, currentTime)
    }

    @Test
    fun aLossAfterTheTicketWasSentNeverSendsItAgain() = runTest {
        val play = play()
        play.dialer.on({
            it.open()
            it.drop()
        })
        assertRefused("connection_lost") { play.join() }
        assertEquals(1, play.dialer.sockets.size)
        assertEquals(1, play.transport.requests("join").size)
    }

    @Test
    fun theRoomCanRefuseTheTicket() = runTest {
        val answers =
            listOf<Pair<String, (ScriptedSocket) -> Unit>>(
                "invalid_ticket" to { it.drop(4000, "invalid_ticket") },
                "denied" to { it.drop(4003) },
                "bad_frame" to { it.receive("not json") },
                "bad_frame" to { it.receive(byteArrayOf(1, 2)) },
                "unexpected_welcome" to { it.receive("""{"type":"room"}""") },
                "unexpected_welcome" to { it.receive(Sample.welcome(Sample.room(id = "other"))) },
            )
        for ((code, answer) in answers) {
            val play = play()
            play.dialer.on({
                it.open()
                answer(it)
            })
            assertRefused(code) { play.join() }
            assertEquals(1, play.dialer.sockets.size)
            assertNotNull(play.dialer.sockets[0].closed)
        }
    }

    @Test
    fun aSilentServerTimesOut() = runTest {
        val play = play()
        play.dialer.on({ it.open() })
        assertRefused("timeout") { play.join() }
        assertEquals(5000, currentTime)
        assertNotNull(play.dialer.sockets[0].closed)
    }

    // Approval

    private fun waiting(fields: String): (ScriptedSocket) -> Unit = {
        it.open()
        it.receive("""{"type":"waiting","roomId":"${Sample.ROOM}","expiresAt":1798149453637$fields}""")
    }

    @Test
    fun waitsForTheHost() = runTest {
        val play = play()
        play.dialer.on(waiting(""","waitMs":60000"""))
        val entry = async { play.join() }
        advanceTimeBy(64_000)
        assertEquals(listOf<RoomWait>(RoomWait.Approval(1_798_149_453_637)), play.progress)
        play.dialer.sockets[0].receive(Sample.welcome())
        val room = entry.await()
        advanceTimeBy(60_000)
        assertEquals(connected, room.snapshot().status, "The deadline of the wait is over")
        assertNull(play.dialer.sockets[0].closed)
    }

    @Test
    fun anUnansweredRequestExpires() = runTest {
        for ((fields, seconds) in listOf(
            ""","waitMs":1000""" to 6,
            "" to 65,
            ""","waitMs":-5""" to 5,
            ""","waitMs":1.5""" to 65,
            ""","waitMs":999999999""" to 86_405,
        )) {
            val play = play()
            val before = currentTime
            play.dialer.on(waiting(fields))
            assertRefused("request_expired") { play.join() }
            assertEquals(seconds * 1000L, currentTime - before)
        }
    }

    @Test
    fun theHostDeclines() = runTest {
        val play = play()
        play.dialer.on({
            waiting("")(it)
            it.drop(4002, "declined")
        })
        assertRefused("declined") { play.join() }
    }

    @Test
    fun givingUpWhileWaitingClosesTheSocket() = runTest {
        val play = play()
        play.dialer.on(waiting(""))
        val entry = launch { play.join() }
        runCurrent()
        assertNull(play.dialer.sockets[0].closed)
        entry.cancelAndJoin()
        assertNotNull(play.dialer.sockets[0].closed)
    }
}
