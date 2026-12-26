package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.SessionEvent
import me.onvo.play.json.JSONSlices

/** A page that attacks its host while everything around it changes. */
class GameSessionHostileTest {
    private fun room(
        number: Int,
        documents: FakeDocuments,
    ): FakeRoom {
        val room = roomFixture(audience = RoomAudience(group = RoomGroup("red", "Red"), scope = "s1"))
        val (me, other) = room.members
        return FakeRoom(
            room.copy(
                listing = room.listing.copy(id = "room-$number", name = Secret),
                policy = RoomPolicy(voiceIncluded = true, tier = Secret, audioBitrate = 1, warningSeconds = 1.0),
                requests = listOf(RoomJoinRequest(id = Secret, member = Secret, expiresAt = 1.0)),
                banned = listOf(Secret),
                members = listOf(me.copy(role = Secret), other.copy(group = Secret)),
            ),
            documents,
        )
    }

    @Test
    fun `thousands of hostile messages`() = runTest {
        for (seed in 1..6) attack(seed)
    }

    private suspend fun TestScope.attack(seed: Int) {
        val page = HostilePage(seed)
        val service = FakeService()
        val documents = FakeDocuments("room")
        val bench = SessionBench(this, game = PlayGame(id = "moss", title = Secret, online = true), service = service)
        val rooms = mutableListOf(room(0, documents))
        bench.connect()
        bench.enter(rooms[0])
        val start = bench.time

        for (step in 0 until 200) {
            val sessions = List(6) { bench.session.sessionID } + listOf("", "id-1", "null")
            repeat(25) { bench.session.receive(page.message(sessions), gesture = page.random.nextBoolean()) }
            // Some of the changes below come while the messages still wait, and some after them.
            if (page.random.nextBoolean()) testScheduler.runCurrent()
            bench.time += page.random.nextInt(200)
            val room = rooms.last()
            when (step % 20) {
                3 -> room.change { it.withScope(if (it.audience.scope == "s1") "s2" else "s1") }
                5 -> room.change { it.copy(status = RoomSnapshot.Status.Reconnecting) }
                6 -> room.change { it.copy(status = RoomSnapshot.Status.Connected, version = it.version + 1) }
                8 -> bench.session.setPageSuspended(true)
                9 -> room.say(RoomEvent.Chat(RoomChatMessage(Secret, "other", Secret, RoomChatTarget.Room)))
                10 -> bench.session.setPageSuspended(false)
                11 -> room.refusal = PlayError(Secret)
                12 -> documents.failure = PlayError(Secret)
                13 -> {
                    room.refusal = null
                    documents.failure = null
                }
                15 -> {
                    bench.session.pageLost()
                    bench.session.pageConnected()
                    bench.session.receive("""{"type":"ready"}""", gesture = false)
                }
                18 -> bench.session.leaveRoom()
                19 -> {
                    rooms += room(rooms.size, documents)
                    bench.enter(rooms.last(), creating = true)
                }
            }
        }

        // Still working, and a new page starts clean.
        val ready = bench.app.count { it is SessionEvent.Ready }
        bench.connect("""{"type":"ready"}""")
        assertEquals(ready + 1, bench.app.count { it is SessionEvent.Ready })
        assertEquals(ack(77, "invalid_command"), bench.command(77, "nonsense", null))
        val elapsed = bench.time - start
        checkMessages(bench.messages)
        checkCalls(rooms.flatMap { it.calls }, elapsed)
        assertTrue(bench.app.count { it is SessionEvent.Positions } <= elapsed / 80 + 1)
        val stores = listOf(documents, service.account, service.shared)
        assertTrue(stores.sumOf { it.calls.size } in 1..12 * (elapsed / 1000 + 1).toInt())
        bench.session.close()
    }

    private fun checkMessages(messages: List<String>) {
        val codes =
            (
                "session_changed group_changed too_large offline invalid_command invalid_event stale_version rate_limit " +
                    "rate_limited validation_failed storage_unavailable unavailable joining"
            ).split(" ")
        for (message in messages) {
            assertFalse(Secret in message, message)
            val fields = JSONSlices(message)
            assertTrue(assertNotNull(fields.string("type")) in listOf("view", "ack", "event", "sync", "signal", "data"), message)
            fields.string("error")?.let { assertTrue(it in codes, it) }
        }
    }

    private fun checkCalls(
        calls: List<String>,
        elapsed: Double,
    ) {
        val moves = calls.filter { it.startsWith("signal ") || it.startsWith("sync ") }
        val commands = calls.filter { it.startsWith("send ") || it.startsWith("state ") }
        assertTrue(moves.isNotEmpty())
        assertTrue(commands.isNotEmpty())
        assertTrue(moves.size <= 4 + elapsed * 0.03)
        assertTrue(commands.size <= 48 * (elapsed / 1000 + 1))
        for (call in commands) assertTrue(call.encodeToByteArray().size < MaxPayloadBytes + 100)
        // Only what the page may do: no moderation, no chat, no leaving on its own.
        assertEquals(setOf("leave"), calls.toSet() - moves.toSet() - commands.toSet())
    }

    /** The longest messages the relay lets through, in the shapes that cost the most. */
    @Test
    fun `the largest messages are handled in time`() = runTest(timeout = 120.seconds) {
        val bench = SessionBench(this)
        bench.connect()
        bench.enter(room(0, FakeDocuments("room")))
        val session = bench.session.sessionID
        val digits = "7".repeat(250_000)
        val payloads =
            listOf(
                (0 until 30_000).joinToString(",", "{", "}") { "\"$it\":1" },
                List(40_000) { "\"a\":1" }.joinToString(",", "{", "}"),
                digits,
                "0.$digits",
                "1e$digits",
                "\"" + "\\u00e9".repeat(40_000) + "\"",
                "{\"a\":[".repeat(40_000),
                "[".repeat(125_000) + "]".repeat(125_000),
            )
        val heads =
            listOf(
                """"type":"positions","positions"""",
                """"type":"signal","payload"""",
                """"type":"ready","graphics"""",
                """"id":1,"type":"storage","payload"""",
                """"type":"event","id"""",
                """"x":1,"type"""",
            )
        val time =
            measureTime {
                for (payload in payloads) {
                    for (head in heads) {
                        bench.session.receive("""{"session":"$session",$head:$payload}""", gesture = true)
                        bench.settle()
                    }
                }
            }
        // Far above what it takes, and far below what anything quadratic would take.
        assertTrue(time < 30.seconds, "$time")
    }

    private companion object {
        /** In every text that a game must never see. */
        const val Secret = "SECRET"
    }
}
