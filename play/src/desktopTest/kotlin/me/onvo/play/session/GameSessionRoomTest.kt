package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import me.onvo.play.contract.GamePanelRequest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomDataChange
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait
import me.onvo.play.contract.SessionEvent
import me.onvo.play.json.JSONValue

/** Entering, following and leaving a room, and what the game may do in it. */
class GameSessionRoomTest {
    private fun said(
        value: String,
        from: String = "other",
        name: String = "play",
    ) = RoomEvent.Event(from, name, json(value), isPrivate = false)

    private fun moved(
        value: String,
        from: String = "other",
        name: String = "play",
    ) = RoomEvent.Signal(from, name, json(value))

    // Entering and leaving

    @Test
    fun `joining and leaving`() = runTest {
        val (bench, room) = joined()
        assertEquals(
            listOf(
                SessionEvent.Entering(true),
                SessionEvent.Entered(roomFixture(), created = false),
                SessionEvent.Entering(false),
            ),
            bench.app.drop(1),
        )
        assertEquals(listOf("solo", "joining", "connected"), bench.connections)
        val sessions = bench.views.map { it["session"]?.string }
        assertEquals(sessions[0], sessions[1])
        assertNotEquals(sessions[1], sessions[2])

        bench.session.leaveRoom()
        bench.settle()
        assertEquals(listOf("leave"), room.calls)
        assertEquals(SessionEvent.Left(reason = null, last = roomFixture()), bench.app.last())
        assertEquals("solo", bench.connections.last())
        assertNull(bench.views.last()["leaveReason"])
        assertFalse(bench.views.last()["session"]?.string in sessions)
    }

    /** What a game may know about the player alone: whether an account plays openly, and a nickname. */
    @Test
    fun `how the player shows up after a room`() = runTest {
        for ((hasAccount, me, solo) in listOf(
            Triple(true, RoomMember("me"), "true {}" to "true {}"),
            Triple(true, RoomMember("me", anonymous = true, guestName = "Mira"), "true {}" to "false Mira"),
            Triple(false, RoomMember("me", guest = true, guestName = "Mira"), "false {}" to "false Mira"),
            Triple(false, RoomMember("me", guest = true), "false {}" to "false {}"),
            // The service never sends a nickname with a public profile. If it did, the game would not see it.
            Triple(true, RoomMember("me", guestName = "Mira"), "true {}" to "true {}"),
        )) {
            val bench = SessionBench(this, service = FakeService(hasAccount = hasAccount))

            fun profile() = bench.views.last().let { view ->
                val names = view["names"]?.raw?.text.orEmpty()
                "${view["soloProfile"]?.bool} ${if ("Mira" in names) "Mira" else names}"
            }
            bench.connect()
            assertEquals(solo.first, profile())
            bench.enter(FakeRoom(roomFixture().let { it.copy(members = listOf(me) + it.members.drop(1)) }))
            assertNull(bench.views.last()["soloProfile"])
            val names = if (me.nickname == null) "{}" else """{"me":"Mira"}"""
            assertEquals(
                names,
                bench.views
                    .last()["names"]
                    ?.raw
                    ?.text,
            )
            bench.session.leaveRoom()
            bench.settle()
            assertEquals(solo.second, profile())
        }
    }

    /** The game means the room when it saves now. Its solo progress must not get that. */
    @Test
    fun `nothing is saved on the way into a room`() = runTest {
        val room = FakeRoom(roomFixture())
        val answer = CompletableDeferred<Unit>()
        val service =
            FakeService {
                answer.await()
                room
            }
        val bench = SessionBench(this, service = service, save = json("1"))
        bench.connect()
        val entering = bench.start { bench.session.joinRoom("room", RoomJoinOptions()) }
        bench.settle()
        assertEquals(false, bench.views.last()["connected"]?.bool)
        for ((id, type) in listOf(1 to "save", 2 to "event")) {
            assertEquals(ack(id, "joining"), bench.command(id, type, """{"data":2}""", ""","version":0"""))
        }
        // Reading documents goes on.
        assertTrue("result" in bench.command(3, "storage", """{"op":"list"}""").orEmpty())
        answer.complete(Unit)
        entering.join()
        bench.settle()
        assertEquals(emptyList(), bench.solo.writes)
        assertEquals(emptyList(), room.calls)
    }

    @Test
    fun `the room ends by itself`() = runTest {
        val (bench, room) = joined()
        room.change { it.copy(status = RoomSnapshot.Status.Closed, reason = "host_timeout") }
        bench.settle()
        assertNull(bench.session.currentRoom())
        val left = assertIs<SessionEvent.Left>(bench.app.last())
        assertEquals("host_timeout", left.reason)
        assertEquals(RoomSnapshot.Status.Closed, left.last?.status)
        assertEquals("host_timeout", bench.views.last()["leaveReason"]?.string)
    }

    @Test
    fun `a new room can start from the solo save`() = runTest {
        val game = PlayGame(id = "moss", title = "Moss", online = true, roomStartsFromSolo = true)
        val bench = SessionBench(this, game = game, save = json("""{"level":3}"""))
        bench.connect()
        val room = FakeRoom(roomFixture())
        // The stream still holds the empty room from before the save arrived.
        room.say(RoomEvent.Snapshot(roomFixture()))
        room.onSetState = { new -> new.change { it.copy(state = json("""{"level":3}"""), version = 1) } }
        bench.enter(room, creating = true)
        room.change { it.copy(version = 2) }
        bench.settle()
        assertEquals(listOf("""state {"level":3} -"""), room.calls)
        val online = bench.views.filter { it["online"]?.bool == true }
        assertEquals(listOf(1, 2), online.map { it["version"]?.int }, "the game never sees the empty world")
        assertEquals("""{"level":3}""", online.first()["data"]?.raw?.text)

        // Somebody else's room keeps its own world.
        val other = FakeRoom(roomFixture())
        SessionBench(this, game = game, save = json("1")).enter(other)
        assertEquals(emptyList(), other.calls)
    }

    @Test
    fun `waiting and failing`() = runTest {
        val service =
            FakeService { progress ->
                progress(RoomWait.Queue(3))
                progress(RoomWait.Queue(2))
                throw PlayError("room_full", status = 409)
            }
        val bench = SessionBench(this, service = service)
        bench.connect()
        bench.session.createRoom(RoomOptions())
        bench.settle()
        assertEquals(
            listOf(
                SessionEvent.Entering(true),
                SessionEvent.Waiting(RoomWait.Queue(3)),
                SessionEvent.Waiting(RoomWait.Queue(2)),
                SessionEvent.EntryFailed(PlayError("room_full", status = 409)),
                SessionEvent.Entering(false),
            ),
            bench.app.drop(1),
        )
        assertEquals(listOf("solo", "joining", "solo"), bench.connections)
    }

    @Test
    fun `an entry that is given up gives the seat back`() = runTest {
        for (ending in listOf("cancel", "leave", "close", "caller")) {
            val late = FakeRoom(roomFixture())
            val answer = CompletableDeferred<Unit>()
            val reports = mutableListOf<(RoomWait) -> Unit>()
            val service =
                FakeService { progress ->
                    reports += progress
                    // The answer is on its way already and can not be called back.
                    withContext(NonCancellable) { answer.await() }
                    late
                }
            val bench = SessionBench(this, service = service)
            bench.connect()
            val entering = bench.start { bench.session.joinRoom("room", RoomJoinOptions()) }
            bench.session.joinRoom("second", RoomJoinOptions())
            when (ending) {
                "cancel" -> bench.session.cancelEntry()
                "leave" -> bench.session.leaveRoom()
                "close" -> bench.session.close()
                "caller" -> entering.cancel()
            }
            bench.settle()
            reports.single()(RoomWait.Queue(1))
            answer.complete(Unit)
            entering.join()
            bench.settle()
            assertEquals(listOf("leave"), late.calls, ending)
            assertNull(bench.session.currentRoom())
            val isClosed = ending == "close"
            val events = listOfNotNull(SessionEvent.Entering(true), SessionEvent.Entering(false).takeUnless { isClosed })
            assertEquals(events, bench.app.drop(1), ending)
            assertEquals(listOfNotNull("solo", "joining", "solo".takeUnless { isClosed }), bench.connections, ending)
        }
    }

    @Test
    fun `cancelling reaches a service that waits`() = runTest {
        var isStopped = false
        val service =
            FakeService {
                try {
                    awaitCancellation()
                } finally {
                    isStopped = true
                }
            }
        val bench = SessionBench(this, service = service)
        bench.connect()
        bench.start { bench.session.createRoom(RoomOptions()) }
        bench.session.cancelEntry()
        bench.settle()
        assertTrue(isStopped)
        assertEquals(listOf<SessionEvent>(SessionEvent.Entering(true), SessionEvent.Entering(false)), bench.app.drop(1))
        // The next try is a new one.
        bench.enter(FakeRoom(roomFixture()))
        assertEquals("connected", bench.connections.last())
    }

    @Test
    fun `leaving and closing go on without their caller`() = runTest {
        for (isClosing in listOf(false, true)) {
            val (bench, room) = joined()
            room.gate.hold()
            val caller = bench.start { if (isClosing) bench.session.close() else bench.session.leaveRoom() }
            caller.cancel()
            bench.settle()
            assertFalse(room.hasLeft)
            room.gate.release()
            bench.settle()
            assertTrue(room.hasLeft)
            assertNull(bench.session.currentRoom())
        }
    }

    @Test
    fun `a room that is closed on arrival`() = runTest {
        val (bench, room) = joined(roomFixture().copy(status = RoomSnapshot.Status.Closed, reason = "ended"))
        assertIs<SessionEvent.Left>(bench.app[bench.app.size - 2])
        assertEquals("ended", bench.views.last()["leaveReason"]?.string)
        assertEquals(listOf("leave"), room.calls)
    }

    @Test
    fun `the room ends during a command`() = runTest {
        val (bench, room) = joined()
        val old = bench.session.sessionID
        room.gate.hold()
        room.refusal = PlayError("kicked")
        bench.post(1, "event", """{"data":1}""")
        bench.settle()
        assertEquals(1, room.calls.size)
        room.change { it.copy(status = RoomSnapshot.Status.Closed, reason = "kicked") }
        bench.settle()
        // On its way before the page knew.
        bench.session.receive("""{"id":2,"type":"save","session":"$old","payload":1,"version":0}""", gesture = false)
        assertEquals(ack(2, "session_changed"), bench.answer(2), "a save for the room is not a solo save")
        room.gate.release()
        assertEquals(ack(1, "kicked"), bench.answer(1))
        assertEquals(emptyList(), bench.solo.writes)
    }

    @Test
    fun `nothing of an earlier room reaches the next`() = runTest {
        val (bench, first) = joined()
        val second = FakeRoom(roomFixture(host = "other"))
        bench.session.leaveRoom()
        bench.enter(second)
        val count = bench.messages.size
        first.say(said("1"))
        first.change { it.copy(version = 7) }
        second.say(said("2"))
        assertEquals(listOf("""{"type":"event","from":"other","payload":2}"""), bench.settle().drop(count))
        assertEquals(0, bench.session.currentRoom()?.version)
    }

    @Test
    fun `a page replaced in its sleep starts clean`() = runTest {
        val (bench, room) = joined()
        bench.session.setPageSuspended(true)
        room.gate.hold()
        bench.post(1, "event", """{"data":1}""")
        bench.settle()
        room.say(said("1"))
        room.change { it.copy(version = 1) }
        val count = bench.settle().size
        bench.session.pageLost()
        bench.session.pageConnected()
        bench.settle()
        room.gate.release()
        room.say(said("2"))
        room.change { it.copy(version = 2) }
        assertEquals(count, bench.settle().size)
        bench.session.setPageSuspended(false)
        assertEquals(count + 2, bench.settle().size)
        assertEquals(2, bench.views.last()["version"]?.int)
        assertEquals("""{"type":"event","from":"other","payload":2}""", bench.messages.last())
    }

    @Test
    fun `a room without a page and a page that comes back`() = runTest {
        val bench = SessionBench(this)
        val room = FakeRoom(roomFixture(host = "other"))
        bench.enter(room)
        room.say(said("1"))
        assertEquals(emptyList(), bench.settle())
        bench.connect()
        assertEquals(listOf("connected"), bench.connections)
        bench.session.pageLost()
        room.change { it.copy(version = 4) }
        bench.settle()
        bench.session.pageConnected()
        bench.settle()
        assertEquals(2, bench.views.size)
        assertEquals(4, bench.views.last()["version"]?.int)
        assertEquals(emptyList(), room.calls)
        bench.session.close()
        assertEquals(listOf("leave"), room.calls)
    }

    // From the room

    @Test
    fun `what the room says reaches the game`() = runTest {
        val (bench, room) = joined()
        val session = bench.session.sessionID
        val count = bench.messages.size
        val message = RoomChatMessage("1", "me", "hi", RoomChatTarget.Room)
        for (event in listOf(
            said("""{"b":1.0,"a":2}"""),
            said("1", from = "me"),
            said("1", name = "secret"),
            moved("[1]"),
            moved("1", from = "me"),
            moved("2", name = "sync.car"),
            moved("2", name = "syncopate"),
            RoomEvent.Data(RoomDataChange(collection = "coats", key = "k", revision = null)),
            RoomEvent.Chat(message),
            RoomEvent.Release(ReleaseNotice(version = 4)),
        )) {
            room.say(event)
        }
        assertEquals(
            listOf(
                """{"type":"event","from":"other","payload":{"b":1.0,"a":2}}""",
                """{"type":"signal","from":"other","payload":[1]}""",
                """{"type":"sync","session":"$session","from":"other","name":"car","payload":2}""",
                """{"type":"data","session":"$session","payload":{"collection":"coats","key":"k","revision":null}}""",
            ),
            bench.settle().drop(count),
        )
        assertEquals(listOf(SessionEvent.Chat(message), SessionEvent.Release(ReleaseNotice(version = 4))), bench.app.takeLast(2))
    }

    @Test
    fun `the app sees every change and the game only its own`() = runTest {
        val (bench, room) = joined()
        val views = bench.views.size
        room.change { snapshot -> snapshot.withOther { it.copy(muted = true) } }
        room.change { it.copy(listing = it.listing.copy(locked = true)) }
        room.change { it.copy(version = 1) }
        room.change { it.copy(status = RoomSnapshot.Status.Reconnecting) }
        // After a restart of the room's server the world may be an older one.
        room.change { it.copy(status = RoomSnapshot.Status.Connected, version = 0) }
        bench.settle()
        assertEquals(5, bench.app.count { it is SessionEvent.Room })
        assertEquals(views + 3, bench.views.size)
        assertEquals(0, bench.views.last()["version"]?.int)
    }

    @Test
    fun `a sleeping page wakes up with the newest state`() = runTest {
        val (bench, room) = joined()
        val count = bench.messages.size
        bench.session.setPageSuspended(true)
        bench.settle()
        for (version in 1..3) room.change { it.copy(version = version) }
        room.say(moved("1"))
        room.say(said("\"e\""))
        room.say(moved("2"))
        room.say(RoomEvent.Release(ReleaseNotice(version = 4)))
        assertEquals(count, bench.settle().size)
        assertIs<SessionEvent.Release>(bench.app.last(), "the app does not sleep with the page")
        bench.session.setPageSuspended(false)
        val caughtUp = bench.settle().drop(count)
        assertEquals(3, caughtUp.size)
        assertTrue(""""version":3""" in caughtUp[0])
        assertEquals(
            listOf("""{"type":"event","from":"other","payload":"e"}""", """{"type":"signal","from":"other","payload":2}"""),
            caughtUp.drop(1),
        )
    }

    // To the room

    @Test
    fun `events keep their order and do not wait for each other`() = runTest {
        val (bench, room) = joined()
        room.gate.hold()
        for (id in 1..20) bench.post(id, "event", """{"data":$id}""")
        bench.settle()
        assertEquals((1..20).map { "send play $it -" }, room.calls)
        assertFalse(bench.messages.any { """"ack"""" in it })
        room.gate.release()
        assertEquals(ack(20), bench.answer(20))
    }

    @Test
    fun `receivers of an event`() = runTest {
        val audience = RoomAudience(group = RoomGroup("red", "Red"), scope = "s1")
        val (bench, room) = joined(roomFixture(audience = audience))
        val cases =
            listOf(
                """{"data":1,"to":null}""" to null,
                """{"data":2,"to":""}""" to null,
                """{"data":3,"to":"other"}""" to null,
                """{"data":4,"to":"@group","groupScope":"s1"}""" to null,
                """{"data":5,"to":"@group","groupScope":"s0"}""" to "group_changed",
                """{"data":6,"to":"@group"}""" to "group_changed",
                """{"to":"other"}""" to "invalid_event",
                "null" to "invalid_event",
                """{"data":1,"to":{}}""" to "invalid_event",
                """{"data":1,"to":"${"x".repeat(65)}"}""" to "invalid_event",
            )
        cases.forEachIndexed { index, (payload, code) ->
            assertEquals(ack(index + 1, code), bench.command(index + 1, "event", payload), payload)
        }
        assertEquals(listOf("send play 1 -", "send play 2 -", "send play 3 other", "send play 4 @group:s1"), room.calls)
    }

    @Test
    fun `only the host saves the world`() = runTest {
        val (guest, other) = joined(roomFixture(host = "other", version = 3))
        assertEquals(ack(1, "host_only"), guest.command(1, "save", "1", ""","version":3"""))
        assertEquals(emptyList(), other.calls)

        val (bench, room) = joined(roomFixture(version = 3))
        assertEquals(ack(1), bench.command(1, "save", """{"z":1}""", ""","version":3"""))
        room.refusal = PlayError("stale_version")
        assertEquals(ack(2, "stale_version"), bench.command(2, "save", "2", ""","version":2"""))
        room.refusal = PlayError("Token abc of somebody")
        assertEquals(ack(3, "unavailable"), bench.command(3, "save", "3", ""","version":3"""))
        room.refusal = IllegalStateException("private")
        assertEquals(ack(4, "unavailable"), bench.command(4, "save", "4", ""","version":3"""))
        assertEquals(listOf("""state {"z":1} 3""", "state 2 2", "state 3 3", "state 4 3"), room.calls)
        assertEquals(emptyList(), bench.solo.writes)
    }

    @Test
    fun `a saved world is seen before the answer`() = runTest {
        val (bench, room) = joined()
        // The service sends the new world first and the acknowledgement right after it.
        room.onSetState = { new ->
            repeat(20) { new.say(moved("$it")) }
            new.change { it.copy(version = it.version + 1) }
        }
        for (id in 1..60) {
            assertEquals(ack(id), bench.command(id, "save", "$id", ""","version":${id - 1}"""))
            val before = bench.messages.take(bench.messages.indexOf(ack(id)))
            assertTrue(before.any { """"version":$id,"online"""" in it }, "save $id")
            bench.settle()
        }
    }

    @Test
    fun `a save is answered when the room ends meanwhile`() = runTest {
        val (bench, room) = joined()
        // The version of this save never arrives as a change of its own.
        room.onSetState = { new -> new.room = new.room.copy(version = 9) }
        assertNull(bench.command(1, "save", "1", ""","version":0"""))
        room.change { it.copy(status = RoomSnapshot.Status.Closed, version = 0) }
        assertEquals(ack(1), bench.answer(1))
    }

    @Test
    fun movement() = runTest {
        val (bench, room) = joined(roomFixture(audience = RoomAudience(scope = "s1")))
        val session = bench.session.sessionID

        fun move(
            type: String,
            fields: String,
            from: String = session,
        ) {
            bench.session.receive("""{"type":"$type","session":"$from",$fields}""", gesture = false)
            bench.settle()
        }
        move("signal", """"payload":{"x":1}""")
        move("sync", """"name":"car","payload":[1.5]""")
        move("signal", """"payload":2,"to":"@group","groupScope":"s1"""")
        for (fields in listOf(""""payload":3,"to":"@group","groupScope":"s0"""", """"payload":3,"to":"other"""", """"none":1""")) {
            move("signal", fields)
        }
        for (name in listOf("1car", "", "a b", "n".repeat(60))) move("sync", """"name":"$name","payload":3""")
        move("signal", """"payload":4""", from = "old")
        assertEquals(listOf("""signal play {"x":1}""", "sync sync.car [1.5]", "signal play 2 group"), room.calls)

        // A refused one is lost without a word.
        room.refusal = PlayError("too_large")
        val count = bench.messages.size
        move("signal", """"payload":5""")
        assertEquals(count, bench.messages.size)

        // A burst in one frame is cut to four.
        room.calls.clear()
        repeat(10) { bench.session.receive("""{"type":"signal","session":"$session","payload":$it}""", gesture = false) }
        bench.settle()
        assertEquals((0..3).map { "signal play $it" }, room.calls)
    }

    @Test
    fun `positions are cleaned and spaced`() = runTest {
        val (bench, _) = joined()
        val count = bench.app.size

        fun place(
            positions: String,
            after: Double,
        ) {
            bench.time += after
            val text = """{"type":"positions","session":"${bench.session.sessionID}","positions":$positions}"""
            bench.session.receive(text, gesture = false)
            testScheduler.runCurrent()
        }
        place("""{"me":[1,2],"other":[1,2,3],"stranger":[1,1]}""", after = 1000.0)
        place("""{"me":[9,9]}""", after = 0.0)
        place("""{"me":[1,2,3,4],"other":[5,null]}""", after = 80.0)
        place("\"far\"", after = 80.0)
        place("""{"me":[3,4,5,6],"other":[-1e2,0]}""", after = 80.0)
        assertEquals(
            listOf(
                SessionEvent.Positions(mapOf("me" to listOf(1.0, 2.0), "other" to listOf(1.0, 2.0, 3.0))),
                SessionEvent.Positions(mapOf("other" to listOf(-100.0, 0.0))),
            ),
            bench.app.drop(count),
        )
    }

    @Test
    fun `profile of a player in the room`() = runTest {
        val (bench, _) = joined()
        val count = bench.app.size
        for (seat in listOf("other", "stranger")) {
            val text = """{"type":"profile","session":"${bench.session.sessionID}","seat":"$seat"}"""
            bench.session.receive(text, gesture = true)
        }
        bench.settle()
        assertEquals(listOf<SessionEvent>(SessionEvent.Panel(GamePanelRequest.Profile("other"))), bench.app.drop(count))
    }

    @Test
    fun `the app talks to the room`() = runTest {
        val (bench, room) = joined()
        bench.session.perform(RoomCommand.Lock(true))
        bench.session.chat("hi", RoomChatTarget.Group)
        bench.session.reconnectNow()
        assertEquals(listOf("perform ${RoomCommand.Lock(true)}", "chat hi", "reconnect"), room.calls)
        bench.session.leaveRoom()
        val refusal = runCatching { bench.session.perform(RoomCommand.End) }.exceptionOrNull()
        assertEquals("offline", (refusal as? PlayError)?.code)
    }

    @Test
    fun `a null state is a world as well`() = runTest {
        val (bench, _) = joined()
        assertEquals(JSONValue.Null, bench.views.last()["data"])
    }
}
