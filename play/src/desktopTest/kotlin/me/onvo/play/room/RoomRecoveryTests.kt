package me.onvo.play.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCommand
import me.onvo.play.json.RawJSON
import me.onvo.play.room.ScriptedTransport.Answer
import me.onvo.play.room.ScriptedTransport.Companion.data
import me.onvo.play.room.ScriptedTransport.Companion.refusal

class RoomRecoveryTests {
    private val withoutWindow = """{"roomId":"${Sample.ROOM}","ticket":"t"}"""

    private suspend fun TestScope.seat(ticket: String = Sample.ticket()) = Seat.take(this, ticket)

    /** Lets the time pass, including what happens at its very end. */
    private fun TestScope.pass(milliseconds: Long) {
        advanceTimeBy(milliseconds)
        runCurrent()
    }

    // Resuming

    @Test
    fun aLostConnectionIsResumedWithANewTicket() = runTest {
        val seat = seat()
        val first = seat.socket
        val open = async { runCatching { seat.room.perform(RoomCommand.Ready(true)) } }
        runCurrent()
        first.drop()
        assertRefused("connection_lost") { open.await().getOrThrow() }
        assertRefused("offline") { seat.room.perform(RoomCommand.Ready(true)) }
        assertEquals(listOf(reconnecting), seat.statuses)
        pass(150)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        assertEquals(2, seat.play.dialer.sockets.size)
        assertEquals("onvo.v1.0001", seat.socket.subprotocol)
        assertEquals(listOf("""{"v":1,"type":"auth","ticket":"t2"}"""), seat.socket.sent)
        assertEquals(
            "{}",
            seat.play.transport
                .requests("resume")[0]
                .body,
        )
        // The answer to an old command must not reach a new one, so the numbers go on.
        val (command, _) = seat.answered { it.perform(RoomCommand.Ready(true)) }
        assertEquals("2", command["id"]?.string)
    }

    @Test
    fun backsOffLikeTheJavaScriptSDK() = runTest {
        val seat = seat()
        seat.play.time.dice = 0.5
        seat.play.transport.on("resume", refusal(503, "worker_unavailable"))
        val start = currentTime
        seat.socket.drop()
        pass(70_000)
        val listed = RoomRecovery.delays.runningFold(0L) { sum, delay -> sum + delay + 50 }.drop(1)
        assertEquals(listed, seat.resumes.take(7).map { it - start })
        // Then about every three seconds until the window of sixty is over.
        assertTrue(
            seat.resumes
                .drop(6)
                .zipWithNext { a, b -> b - a }
                .all { it == 3500L },
        )
        assertEquals(21, seat.resumes.size)
        assertTrue(seat.hasEnded)
        assertEquals("reconnect_failed", seat.snapshots.last().reason)
        assertEquals(1, seat.play.dialer.sockets.size)
    }

    @Test
    fun withoutARecoveryWindowSevenAttemptsAreMade() = runTest {
        val seat = seat(withoutWindow)
        seat.play.transport.on("resume", Answer.Failure(PlayError.offline))
        seat.socket.drop()
        pass(20_000)
        assertTrue(seat.hasEnded)
        assertEquals(7, seat.resumes.size)
        assertNull(
            seat.play.dialer.sockets[0]
                .subprotocol,
        )
    }

    @Test
    fun aRefusalEndsTheSeatAtOnce() = runTest {
        for ((status, code) in listOf(403 to "banned", 404 to "not_found", 401 to "unauthorized", 409 to "unavailable")) {
            val seat = seat()
            seat.play.transport.on("resume", refusal(status, code))
            seat.socket.drop()
            pass(150)
            assertTrue(seat.hasEnded)
            assertEquals(code, seat.snapshots.last().reason)
            pass(60_000)
            assertEquals(1, seat.resumes.size)
        }
    }

    @Test
    fun passingFailuresAreTriedAgain() = runTest {
        val failures =
            listOf(
                refusal(429, "rate_limited"),
                refusal(408, "whatever"),
                refusal(500, "internal_error"),
                Answer.Status(502, "<html>"),
                Answer.Status(200, "<html>"),
                Answer.Failure(PlayError.timeout),
                Answer.Failure(PlayError.offline),
            )
        for (failure in failures) {
            val seat = seat()
            seat.play.transport.on("resume", failure, data(Sample.ticket("t3")))
            seat.socket.drop()
            pass(550)
            assertEquals(listOf(reconnecting, connected), seat.statuses)
        }
    }

    @Test
    fun aFailedSocketGetsAnotherTicket() = runTest {
        val seat = seat()
        seat.play.transport.on("resume", data(Sample.ticket("t2")), data(Sample.ticket("t3")), data(Sample.ticket("t4")))
        seat.play.dialer.on(
            ScriptedDialer.refuseUpgrade,
            {
                it.open()
                it.drop()
            },
            ScriptedDialer.welcome(),
        )
        seat.socket.drop()
        pass(1450)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        assertEquals(
            listOf(1, 0, 1, 1),
            seat.play.dialer.sockets
                .map { it.sent.size },
        )
        assertEquals(listOf("""{"v":1,"type":"auth","ticket":"t4"}"""), seat.socket.sent)
    }

    @Test
    fun theRoomCanRefuseAResumedSeat() = runTest {
        val seat = seat()
        seat.play.dialer.on({
            it.open()
            it.drop(4001, "banned")
        })
        seat.socket.drop()
        pass(150)
        assertEquals("banned", seat.snapshots.last().reason)
    }

    @Test
    fun leavingStopsResuming() = runTest {
        val seat = seat()
        seat.play.transport.on("resume", Answer.Never)
        seat.socket.drop()
        pass(150)
        assertEquals(1, seat.resumes.size)
        seat.room.leave()
        runCurrent()
        assertTrue(seat.hasEnded)
        assertEquals("left", seat.snapshots.last().reason)
        pass(100_000)
        assertEquals(1, seat.resumes.size)
        assertEquals(1, seat.play.dialer.sockets.size)
    }

    @Test
    fun leavingClosesASocketThatIsStillShakingHands() = runTest {
        val seat = seat()
        seat.play.dialer.on({ it.open() })
        seat.socket.drop()
        pass(150)
        assertNull(seat.socket.closed)
        seat.room.leave()
        runCurrent()
        assertNotNull(seat.socket.closed)
    }

    @Test
    fun movementStartsOverOnANewSocket() = runTest {
        val seat = seat(Sample.ticket("t", ""","motion":1"""))
        seat.play.transport.on("resume", data(Sample.ticket("t2", ""","motion":1""")))
        for (x in 1..2) seat.room.sync("pose", RawJSON.of(x))
        val announced = seat.socket.sent[1]
        seat.socket.drop()
        pass(150)
        seat.room.sync("pose", RawJSON.of(1))
        assertEquals(announced, seat.socket.sent.last(), "The room forgot the old streams")
    }

    @Test
    fun movementWaitingAtTheLossDoesNotBlockTheNewSocket() = runTest {
        val seat = seat()
        for (x in 1..2) seat.room.sync("pose", RawJSON.of(x))
        seat.socket.drop()
        pass(150)
        for (x in 3..4) seat.room.sync("pose", RawJSON.of(x))
        pass(34)
        assertEquals(listOf<Int?>(3, 4), seat.socket.commands.map { it["data"]?.int })
    }

    // Waking up

    @Test
    fun aLiveConnectionSurvivesAPathChange() = runTest {
        val seat = seat()
        val first = launch { seat.room.reconnectNow() }
        runCurrent()
        // Several notices in a row need one check.
        seat.room.reconnectNow()
        assertEquals(1, seat.socket.pings.size)
        seat.socket.pong()
        first.join()
        pass(10_000)
        assertEquals(emptyList(), seat.log)
        assertEquals(1, seat.play.dialer.sockets.size)
        assertNull(seat.socket.closed)
    }

    @Test
    fun aDeadConnectionIsResumedAtOnce() = runTest {
        val seat = seat()
        val old = seat.socket
        val before = currentTime
        seat.room.reconnectNow()
        assertEquals(2000, currentTime - before)
        runCurrent()
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        assertNotNull(old.closed)
        assertEquals(listOf(2000L), seat.resumes.map { it - before }, "Without the usual pause")
    }

    @Test
    fun aFailedPingNeedsNoDeadline() = runTest {
        val seat = seat()
        val check = launch { seat.room.reconnectNow() }
        runCurrent()
        seat.socket.pong(false)
        check.join()
        runCurrent()
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        assertEquals(0, currentTime)
    }

    @Test
    fun aCheckOutlivesWhoeverAskedForIt() = runTest {
        val seat = seat()
        val check = launch { seat.room.reconnectNow() }
        runCurrent()
        check.cancelAndJoin()
        pass(2000)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        // And the next one is not taken for a repetition.
        val again = launch { seat.room.reconnectNow() }
        runCurrent()
        assertEquals(1, seat.socket.pings.size)
        again.cancel()
    }

    @Test
    fun wakingUpShortensTheWaitButKeepsADistance() = runTest {
        val seat = seat()
        seat.play.transport.on("resume", refusal(503, "worker_unavailable"))
        seat.socket.drop()
        pass(150 + 400 + 900 + 1800)
        assertEquals(4, seat.resumes.size)
        // The last attempt was just now, so even many notices only lead to one attempt a second later.
        repeat(5) { seat.room.reconnectNow() }
        pass(999)
        repeat(5) { seat.room.reconnectNow() }
        assertEquals(4, seat.resumes.size)
        pass(1)
        assertEquals(5, seat.resumes.size)
        // Long enough after the last attempt the next one starts right away.
        pass(2000)
        seat.room.reconnectNow()
        runCurrent()
        assertEquals(6, seat.resumes.size)
    }

    @Test
    fun aNoticeGrantsNewAttempts() = runTest {
        val seat = seat(withoutWindow)
        seat.play.transport.on("resume", Answer.Failure(PlayError.offline))
        seat.socket.drop()
        pass(
            RoomRecovery.delays
                .dropLast(1)
                .sum()
                .toLong(),
        )
        // The path came back just before the last attempt. It may need a moment to work.
        pass(3400)
        seat.room.reconnectNow()
        runCurrent()
        assertEquals(7, seat.resumes.size)
        seat.play.transport.on("resume", data(Sample.ticket("t2")))
        pass(3000)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
    }

    @Test
    fun aRequestThatHangsOnTheOldPathIsGivenUp() = runTest {
        val seat = seat()
        seat.play.transport.on("resume", Answer.Never, data(Sample.ticket("t3")))
        seat.socket.drop()
        pass(150)
        // It may still be on its way.
        pass(500)
        seat.room.reconnectNow()
        pass(500)
        assertEquals(1, seat.resumes.size)
        pass(1500)
        seat.room.reconnectNow()
        runCurrent()
        assertEquals(2, seat.resumes.size)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
    }

    @Test
    fun anUnansweredCommandChecksTheConnection() = runTest {
        val seat = seat()
        assertRefused("ack_timeout") { seat.room.perform(RoomCommand.Ready(true)) }
        runCurrent()
        assertEquals(1, seat.socket.pings.size)
        pass(2000)
        assertEquals(listOf(reconnecting, connected), seat.statuses)
    }

    @Test
    fun aClosedRoomIgnoresWakingUp() = runTest {
        val seat = seat()
        seat.socket.drop(4002, "ended")
        runCurrent()
        seat.room.reconnectNow()
        pass(5000)
        assertEquals(emptyList(), seat.resumes)
        assertEquals(0, seat.socket.pings.size)
    }

    // Renewal

    @Test
    fun renewsBeforeTheGrantEnds() = runTest {
        val seat = seat()
        seat.play.transport.on(
            "renew",
            data("""{"expiresAt":1,"renewAfterMs":2000}"""),
            refusal(503, "unavailable"),
            data("""{"renewAfterMs":10}"""),
            refusal(404, "membership_lost"),
        )
        pass(4_000_000)
        // As told, as told, ten seconds after a failure, and never faster than once a second.
        assertEquals(listOf(3_000_000L, 3_002_000L, 3_012_000L, 3_013_000L), seat.play.transport.moments("renew"))
        assertTrue(seat.hasEnded)
        assertEquals("membership_lost", seat.snapshots.last().reason)
    }

    @Test
    fun renewalBelongsToOneConnection() = runTest {
        val seat = seat()
        pass(2_000_000)
        seat.socket.drop()
        pass(2_999_000)
        assertEquals(connected, seat.room.snapshot().status)
        assertEquals(emptyList(), seat.play.transport.moments("renew"), "The new ticket brought a new date")
        pass(2000)
        assertEquals(
            1,
            seat.play.transport
                .moments("renew")
                .size,
        )
    }

    @Test
    fun concurrentConnectionLostStartsOnlyOneRecoveryLoop() = runTest {
        val seat = seat()
        val pendingResume = kotlinx.coroutines.CompletableDeferred<ScriptedTransport.Answer>()
        seat.play.transport.on("resume", Answer.Wait(pendingResume))
        seat.socket.drop()
        pass(150)
        // A second reconnect/loss signal while recovery is already in flight must NOT spawn a
        // parallel recover() loop or issue duplicate resume requests.
        seat.room.reconnectNow()
        seat.room.reconnectNow()
        runCurrent()
        assertEquals(1, seat.resumes.size)
        pendingResume.complete(data(Sample.ticket("t2")))
        runCurrent()
        assertEquals(listOf(reconnecting, connected), seat.statuses)
        assertEquals(2, seat.play.dialer.sockets.size)
    }

    @Test
    fun staleRenewFailureDoesNotCloseResumedSocket() = runTest {
        val seat = seat()
        val stuckRenew = kotlinx.coroutines.CompletableDeferred<ScriptedTransport.Answer>()
        seat.play.transport.on("renew", Answer.Wait(stuckRenew))
        // Trigger renewal at 3,000,000 ms, then drop & reconnect while the old renew is in flight.
        pass(3_000_000)
        seat.socket.drop()
        pass(150)
        assertEquals(connected, seat.room.snapshot().status)
        // Even if the stale renewal from the old socket returns 401/404, the new socket stays open.
        stuckRenew.complete(refusal(401, "unauthorized"))
        runCurrent()
        assertEquals(connected, seat.room.snapshot().status)
        assertTrue(!seat.hasEnded)
    }
}
