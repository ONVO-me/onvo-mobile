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
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCollection
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomDataChange
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomMedium
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.json.RawJSON
import me.onvo.play.network.decoded

class RoomConnectionTests {
    private suspend fun TestScope.seat(
        ticket: String = Sample.ticket(),
        room: String = Sample.room(),
    ) = Seat.take(this, ticket, room)

    private val scoped = Sample.room(audience = ""","scope":"${Sample.SCOPE}"""")

    // Frames

    @Test
    fun passesEverythingOnInOrder() = runTest {
        val seat = seat()
        listOf(
            """{"type":"event","from":"a","name":"play","data":{"b":1.0,"a":2},"private":true}""",
            """{"type":"signal","from":"a","name":"sync.pose","data":[1e2]}""",
            """{"type":"signals","items":[{"from":"a","name":"x","data":1},{"type":"signal","from":"b","name":"y","data":null}]}""",
            """{"type":"chat","id":"1","from":"a","text":"hi é","channel":"room"}""",
            """{"type":"chat","id":"2","from":"a","text":"team","channel":"group"}""",
            """{"type":"chat","id":"3","from":"a","text":"you","channel":"direct","to":"b"}""",
            """{"type":"data","collection":"coats","key":"red","revision":null}""",
            """{"type":"release","version":5,"reloadAt":1798149453637}""",
            """{"type":"release","version":6,"reloadAt":null}""",
            """{"type":"from-the-future","x":1}""",
            """{"type":"requests","requests":[{"id":"r","member":"m","country":null,"guest":true,"spectator":false,"expiresAt":5}]}""",
        ).forEach(seat.socket::receive)
        runCurrent()
        assertEquals(
            listOf(
                RoomEvent.Event("a", "play", RawJSON.trusted("""{"b":1.0,"a":2}"""), isPrivate = true),
                RoomEvent.Signal("a", "sync.pose", RawJSON.trusted("[1e2]")),
                RoomEvent.Signal("a", "x", RawJSON.of(1)),
                RoomEvent.Signal("b", "y", RawJSON.Null),
                RoomEvent.Chat(RoomChatMessage("1", "a", "hi é", RoomChatTarget.Room)),
                RoomEvent.Chat(RoomChatMessage("2", "a", "team", RoomChatTarget.Group)),
                RoomEvent.Chat(RoomChatMessage("3", "a", "you", RoomChatTarget.Direct("b"))),
                RoomEvent.Data(RoomDataChange("coats", "red", null)),
                RoomEvent.Release(ReleaseNotice(5, 1_798_149_453_637.0)),
                RoomEvent.Release(ReleaseNotice(6)),
            ),
            seat.log.dropLast(1),
        )
        assertEquals(listOf(RoomJoinRequest(id = "r", member = "m", guest = true, expiresAt = 5.0)), seat.snapshots.last().requests)
    }

    @Test
    fun aRoomFrameReplacesTheRoomAndKeepsTheSeat() = runTest {
        val seat = seat()
        val changed = Sample.room(""","hostReturnAt":99,"banned":["x"],"version":8""", me = ""","permissions":["mute","fly"]""")
        seat.socket.receive("""{"type":"room","room":$changed}""")
        runCurrent()
        val room = seat.room.snapshot()
        assertEquals(8, room.version)
        assertEquals(Sample.ME, room.selfID)
        assertEquals(99.0, room.hostReturnAt)
        assertEquals(listOf("x"), room.banned)
        assertEquals(listOf(RoomPermission.Mute), room.me?.permissions, "Words from a newer server are skipped")
        assertEquals(2, room.members.size)
        assertEquals(
            listOf(
                RoomCollection("coats", RoomCollection.Writers.Player),
                RoomCollection("plans", RoomCollection.Writers.Group),
            ),
            room.collections,
        )
        assertEquals(240.0, room.rates?.roomHz)
        assertEquals(64_000, room.policy?.audioBitrate)
        assertEquals(3, room.voiceRevision)
        assertEquals("""{"b":1.0,"a":[]}""", room.state.text)
        assertEquals(listOf(room), seat.snapshots)
    }

    @Test
    fun readsBinaryMovement() = runTest {
        val seat = seat(Sample.ticket("t", ""","motion":1"""))
        val header = """["move","${Sample.OTHER}",true,{"x":0}]""".encodeToByteArray()
        seat.socket.receive(byteArrayOf(0x80.toByte(), header.size.toByte(), 0) + header + byteArrayOf(0, 0, 0xC0.toByte(), 0x3F))
        runCurrent()
        assertEquals(listOf<RoomEvent>(RoomEvent.Signal(Sample.OTHER, "move", RawJSON.trusted("""{"x":1.5}"""))), seat.log)
        seat.socket.receive(byteArrayOf(0x3F))
        runCurrent()
        assertTrue(seat.hasEnded)
        assertEquals("bad_motion", seat.snapshots.last().reason)
        assertEquals(4000 to "bad_motion", seat.socket.closed)
    }

    @Test
    fun aBrokenFrameEndsTheRoom() = runTest {
        for (frame in listOf("{", "[]", """{"type":"room","room":{}}""")) {
            val seat = seat()
            seat.socket.receive(frame)
            runCurrent()
            assertTrue(seat.hasEnded)
            assertEquals("bad_frame", seat.snapshots.last().reason)
            assertEquals(4000 to "bad_frame", seat.socket.closed)
        }
        val seat = seat()
        seat.socket.receive(byteArrayOf(1))
        runCurrent()
        assertEquals("bad_frame", seat.snapshots.last().reason, "Binary frames were not agreed on")
    }

    // Commands

    @Test
    fun commandsLookLikeThoseOfTheJavaScriptSDK() = runTest {
        val seat = seat(room = scoped)
        val member = Sample.OTHER

        fun call(operation: suspend (RoomConnection) -> Unit) = operation

        fun perform(command: RoomCommand) = call { it.perform(command) }
        val commands =
            listOf<Pair<suspend (RoomConnection) -> Unit, String>>(
                perform(RoomCommand.Ready(true)) to """"type":"ready","value":true""",
                perform(RoomCommand.Lock(false)) to """"type":"lock","value":false""",
                perform(RoomCommand.Listed(true)) to """"type":"listed","value":true""",
                perform(RoomCommand.Approval(true)) to """"type":"approval","value":true""",
                perform(RoomCommand.Countries(listOf("DE", "EG"))) to """"type":"countries","countries":["DE","EG"]""",
                perform(RoomCommand.Decide("r", false)) to """"type":"decide","request":"r","value":false""",
                perform(RoomCommand.Role(member, "medic")) to """"type":"role","member":"$member","role":"medic"""",
                perform(RoomCommand.Role(member, null)) to """"type":"role","member":"$member","role":null""",
                perform(RoomCommand.Mute(member, true)) to """"type":"mute","member":"$member","value":true""",
                perform(RoomCommand.Mute(member, true, RoomMedium.Voice)) to
                    """"type":"mute","member":"$member","value":true,"medium":"voice"""",
                perform(RoomCommand.Moderator(member, true, listOf(RoomPermission.Kick, RoomPermission.Ban))) to
                    """"type":"moderator","member":"$member","value":true,"permissions":["kick","ban"]""",
                perform(RoomCommand.Moderator(member, false)) to """"type":"moderator","member":"$member","value":false""",
                perform(RoomCommand.Kick(member)) to """"type":"kick","member":"$member"""",
                perform(RoomCommand.Ban(member)) to """"type":"ban","member":"$member"""",
                perform(RoomCommand.Unban(member)) to """"type":"unban","member":"$member"""",
                perform(RoomCommand.Transfer(member)) to """"type":"transfer","member":"$member"""",
                perform(RoomCommand.ChatEnabled(false)) to """"type":"chatPolicy","value":false""",
                perform(RoomCommand.VoiceEnabled(true)) to """"type":"voicePolicy","value":true""",
                perform(RoomCommand.Assign(member, null)) to """"type":"assign","member":"$member","group":null""",
                perform(RoomCommand.Assign(member, "red")) to """"type":"assign","member":"$member","group":"red"""",
                perform(RoomCommand.SelectVoice(RoomVoiceChannel.Group)) to """"type":"selectVoice","channel":"group"""",
                perform(RoomCommand.End) to """"type":"end"""",
                call { it.chat("hi \"you\"", RoomChatTarget.Room) } to
                    """"type":"chat","text":"hi \"you\"","channel":"room"""",
                call { it.chat("hi", RoomChatTarget.Group) } to
                    """"type":"chat","text":"hi","channel":"group","scope":"${Sample.SCOPE}"""",
                call { it.chat("hi", RoomChatTarget.Direct(member)) } to
                    """"type":"chat","text":"hi","channel":"direct","to":"$member"""",
                call { it.send("play", RawJSON.trusted("""{"z":1.0,"a":2}""")) } to
                    """"type":"event","name":"play","data":{"z":1.0,"a":2}""",
                call { it.send("play", RawJSON.Null, member) } to
                    """"type":"event","name":"play","data":null,"to":"$member"""",
                call { it.send("play", RawJSON.Null, "@group") } to
                    """"type":"event","name":"play","data":null,"to":"@group:${Sample.SCOPE}"""",
                call { it.setState(RawJSON.of(1)) } to """"type":"state","state":1,"expectedVersion":7""",
                call { it.setState(RawJSON.of(1), 3) } to """"type":"state","state":1,"expectedVersion":3""",
            )
        commands.forEachIndexed { number, (command, expected) ->
            seat.answered(operation = command)
            assertEquals("""{"v":1,"id":"${number + 1}",$expected}""", seat.socket.sent.last())
        }
        val channels =
            RoomChannels(
                listOf(RoomGroup("red", "Red")),
                RoomChannels.Chat.Both,
                RoomChannels.Voice.Choice,
                direct = false,
                range = 12.0,
            )
        val (sent, _) = seat.answered { it.perform(RoomCommand.Channels(channels)) }
        assertEquals(channels, sent["channels"]?.raw?.decoded<RoomChannels>())
    }

    @Test
    fun aRefusalKeepsItsWord() = runTest {
        val seat = seat()
        assertRefused("host_only") { seat.answered("host_only") { it.perform(RoomCommand.Lock(true)) } }
        assertEquals(connected, seat.room.snapshot().status)
    }

    @Test
    fun checksInputBeforeSending() = runTest {
        val seat = seat()
        val room = seat.room
        for (name in listOf("", "1a", "a b", "é", "a".repeat(65))) {
            assertRefused("invalid_event") { room.send(name, RawJSON.Null) }
            assertRefused("invalid_event") { room.signal(name, RawJSON.Null) }
        }
        assertRefused("invalid_event") { room.send("a", RawJSON.Null, "") }
        assertRefused("invalid_event") { room.send("a", RawJSON.Null, "a".repeat(65)) }
        assertRefused("group_changed") { room.send("a", RawJSON.Null, "@group") }
        assertRefused("invalid_chat") { room.chat(" \n\t\uFEFF", RoomChatTarget.Room) }
        assertRefused("invalid_chat") { room.chat("😀".repeat(251), RoomChatTarget.Room) }
        assertRefused("too_large") { room.send("a", RawJSON.of("a".repeat(16_384))) }
        assertRefused("too_large") { room.signal("a", RawJSON.of("é".repeat(1100))) }
        assertRefused("validation_failed") { room.documents("Coats") }
        assertEquals(emptyList(), seat.socket.commands)
    }

    @Test
    fun anUnansweredCommandTimesOut() = runTest {
        val seat = seat()
        val before = currentTime
        assertRefused("ack_timeout") { seat.room.perform(RoomCommand.Ready(true)) }
        assertEquals(5000, currentTime - before)
        // An answer that comes too late changes nothing.
        seat.socket.acknowledge(seat.socket.commands[0])
        seat.answered { it.perform(RoomCommand.Ready(false)) }
    }

    @Test
    fun aCallerThatGivesUpDisturbsNobody() = runTest {
        val seat = seat()
        val command = launch { seat.room.perform(RoomCommand.Ready(true)) }
        runCurrent()
        command.cancelAndJoin()
        seat.socket.acknowledge(seat.socket.commands[0])
        val (second, _) = seat.answered { it.perform(RoomCommand.Ready(false)) }
        assertEquals("2", second["id"]?.string)
        advanceTimeBy(10_000)
        assertEquals(emptyList(), seat.socket.pings, "The answer came, so nothing has to be checked")
    }

    @Test
    fun tooManyOpenCommandsOrBytesPushBack() = runTest {
        val seat = seat()
        val commands = List(64) { async { seat.room.perform(RoomCommand.Ready(true)) } }
        runCurrent()
        assertEquals(64, seat.socket.commands.size)
        assertRefused("backpressure") { seat.room.perform(RoomCommand.Ready(true)) }
        seat.socket.commands.forEach { seat.socket.acknowledge(it) }
        commands.forEach { it.await() }
        assertEquals(
            64,
            seat.socket.commands
                .distinctBy { it["id"] }
                .size,
        )

        seat.socket.bufferedBytes = 128 * 1024 + 1
        assertRefused("backpressure") { seat.room.perform(RoomCommand.Ready(true)) }
        seat.socket.bufferedBytes = 128 * 1024
        seat.answered { it.perform(RoomCommand.Ready(true)) }
    }

    @Test
    fun voiceAccess() = runTest {
        val seat = seat()
        val access = async { seat.room.voiceAccess() }
        runCurrent()
        assertEquals("voice", seat.socket.commands[0]["type"]?.string)
        seat.socket.receive(
            """{"type":"ack","id":"1","access":{"url":"wss://media.invalid","token":"t","revision":2,"publish":true}}""",
        )
        val grant = access.await()
        assertEquals(2, grant.revision)
        assertNull(grant.audioBitrate)
        assertTrue("media.invalid" !in grant.toString())
        assertRefused("voice_unavailable") { seat.answered { it.voiceAccess() } }
    }

    // Signals

    private fun Seat.signals() = socket.sent.drop(1)

    @Test
    fun signalsTravelAsJSONWithoutMotion() = runTest {
        val seat = seat(room = scoped)
        val data = RawJSON.trusted("""{"y":0.1,"x":1}""")
        assertTrue(seat.room.signal("pose", data))
        assertTrue(seat.room.signal("pose", data, toGroup = true))
        assertEquals(
            listOf(
                """{"v":1,"type":"signal","name":"pose","data":{"y":0.1,"x":1}}""",
                """{"v":1,"type":"signal","name":"pose","data":{"y":0.1,"x":1},"scope":"${Sample.SCOPE}"}""",
            ),
            seat.signals(),
        )
    }

    @Test
    fun movementIsBinaryAndPaced() = runTest {
        val seat = seat(Sample.ticket("t", ""","motion":1"""))
        for (x in 1..3) assertTrue(seat.room.sync("pose", RawJSON.trusted("""{"x":$x,"on":true}""")))
        assertEquals(1, seat.signals().size, "The first pose goes out, the others wait")
        // 30 updates a second for each player.
        advanceTimeBy(34)
        assertEquals(1, seat.signals().size)
        runCurrent()
        assertEquals("000100004040", seat.signals().last(), "Only the latest pose follows")
        advanceTimeBy(1000)
        assertEquals(2, seat.signals().size)
    }

    @Test
    fun signalsAreDroppedWhereTheyMakeNoSense() = runTest {
        suspend fun isSent(
            room: String,
            toGroup: Boolean = false,
            buffered: Int = 0,
        ): Boolean {
            val seat = seat(room = room)
            seat.socket.bufferedBytes = buffered
            return seat.room.signal("pose", RawJSON.Null, toGroup).also { assertEquals(if (it) 1 else 0, seat.signals().size) }
        }
        assertTrue(isSent(Sample.room()))
        assertTrue(isSent(Sample.room(), buffered = 32_768))
        assertTrue(!isSent(Sample.room(), buffered = 32_769))
        assertTrue(!isSent(Sample.room(), toGroup = true))
        assertTrue(!isSent(Sample.room(audience = ""","rulesOnly":true""")))
        assertTrue(!isSent(Sample.room(me = ""","spectator":true""")))
    }

    @Test
    fun aWaitingSignalIsDroppedAfterAGroupChange() = runTest {
        val seat = seat(room = scoped)
        for (x in 1..2) seat.room.sync("pose", RawJSON.of(x), toGroup = true)
        seat.socket.receive("""{"type":"room","room":${Sample.room()}}""")
        advanceTimeBy(1000)
        assertEquals(1, seat.signals().size)
    }

    // Documents

    @Test
    fun roomDocumentsUseTheGrantOfTheSeat() = runTest {
        val seat = seat()
        seat.play.transport.on("coats", ScriptedTransport.data("""{"items":[]}"""))
        seat.room.documents("coats").list()
        val request =
            seat.play.transport.requests
                .last()
        assertEquals("https://test.invalid/v3/play/test/rooms/${Sample.ROOM}/storage/coats", request.url)
        assertEquals("Bearer grant", request.headers["Authorization"])
    }

    @Test
    fun aGroupCollectionBelongsToOneGroup() = runTest {
        val seat = seat(room = scoped)
        seat.play.transport.on("plans", ScriptedTransport.data("""{"items":[]}"""))
        val plans = seat.room.documents("plans")
        plans.list()
        assertTrue(
            seat.play.transport.requests
                .last()
                .url
                .endsWith("/plans?scope=" + Sample.SCOPE),
        )
        seat.socket.receive("""{"type":"room","room":${Sample.room()}}""")
        runCurrent()
        assertRefused("group_changed") { plans.list() }
        assertEquals(
            1,
            seat.play.transport
                .requests("plans")
                .size,
        )
        assertRefused("group_changed") { seat.room.documents("plans").list() }
    }

    // The end

    @Test
    fun leavingTellsTheRoomFirst() = runTest {
        val seat = seat()
        val leaving = launch { seat.room.leave() }
        runCurrent()
        assertEquals(
            "leave",
            seat.socket.commands
                .last()["type"]
                ?.string,
        )
        assertNull(seat.socket.closed)
        seat.socket.acknowledge(seat.socket.commands.last())
        leaving.join()
        runCurrent()
        assertTrue(seat.hasEnded)
        assertEquals(listOf(closed to "left"), seat.snapshots.map { it.status to it.reason })
        assertNotNull(seat.socket.closed)
        seat.room.leave()
        assertRefused("offline") { seat.room.perform(RoomCommand.Ready(true)) }
        assertTrue(!seat.room.signal("pose", RawJSON.Null))
        val requests = seat.play.transport.requests.size
        advanceTimeBy(10_000_000)
        assertEquals(requests, seat.play.transport.requests.size, "No timer is left")
    }

    @Test
    fun leavingDoesNotWaitForeverForASilentRoom() = runTest {
        val seat = seat()
        val before = currentTime
        seat.room.leave()
        assertEquals(5000, currentTime - before)
        assertEquals(closed, seat.room.snapshot().status)
    }

    @Test
    fun leavingGoesOnWhenTheCallerIsCancelled() = runTest {
        val seat = seat()
        val leaving = launch { seat.room.leave() }
        runCurrent()
        leaving.cancelAndJoin()
        seat.socket.acknowledge(seat.socket.commands.last())
        runCurrent()
        assertEquals("left", seat.snapshots.last().reason)
    }

    @Test
    fun theRoomCanEndTheSeat() = runTest {
        for ((code, reason, expected) in listOf(
            Triple(4001, "kicked", "kicked"),
            Triple(4002, "ended", "ended"),
            Triple(4003, "", "denied"),
            Triple(1000, "bye", "connection_lost"),
        )) {
            val seat = seat()
            val open = async { runCatching { seat.room.perform(RoomCommand.Ready(true)) } }
            runCurrent()
            seat.socket.drop(code, reason)
            assertRefused(expected) { open.await().getOrThrow() }
            runCurrent()
            assertTrue(seat.hasEnded)
            assertEquals(listOf<String?>(expected), seat.snapshots.map { it.reason })
            advanceTimeBy(5000)
            assertEquals(emptyList(), seat.resumes)
        }
    }

    @Test
    fun aRoomThatEndsOnRequestNeedsNoAcknowledgement() = runTest {
        val seat = seat()
        val ending = async { seat.room.perform(RoomCommand.End) }
        runCurrent()
        seat.socket.drop(4002, "ended")
        ending.await()
        assertEquals("ended", seat.snapshots.last().reason)
    }
}
