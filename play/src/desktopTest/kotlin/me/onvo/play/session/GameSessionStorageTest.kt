package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomSnapshot

/** Documents a game asks for: whose they are, the limits and the answers. */
class GameSessionStorageTest {
    private val revision = FakeDocuments.Revision
    private val meta = """"key":"map","revision":"$revision","bytes":1,"updated_at":"now""""

    private fun result(
        id: Int,
        rest: String,
    ) = """{"type":"ack","id":$id,$rest}"""

    @Test
    fun answers() = runTest {
        val service = FakeService()
        val bench = SessionBench(this, service = service)
        bench.connect()
        val cases =
            listOf(
                """{"op":"list"}""" to """"result":[{$meta}]""",
                """{"op":"get","key":"map"}""" to """"result":{$meta,"value":null}""",
                """{"op":"get","key":"none"}""" to """"result":null""",
                """{"op":"set","key":"map","value":{"b":1,"a":2},"revision":null}""" to """"result":{$meta}""",
                """{"op":"delete","key":"map","revision":"$revision"}""" to """"result":{"ok":true}""",
                """{"op":"sharedList"}""" to """"result":[{$meta}]""",
                """{"op":"sharedGet","key":"map"}""" to """"result":{$meta,"value":null}""",
                // A forgotten revision is not the same as creating.
                """{"op":"set","key":"map","value":1}""" to """"error":"validation_failed"""",
                """{"op":"set","key":"map","revision":null}""" to """"error":"validation_failed"""",
                """{"op":"delete","key":"map","revision":null}""" to """"error":"validation_failed"""",
                """{"op":"get","key":"../map"}""" to """"error":"validation_failed"""",
                """{"op":"clear"}""" to """"error":"invalid_command"""",
                """{"op":"list","scope":"room","collection":"coats"}""" to """"error":"offline"""",
                """{"op":"sharedList","scope":"room","collection":"coats"}""" to """"error":"invalid_command"""",
            )
        cases.forEachIndexed { index, (payload, answer) ->
            assertEquals(result(index + 1, answer), bench.command(index + 1, "storage", payload), payload)
            bench.settle()
        }
        assertEquals(
            listOf(
                "account list",
                "account get map",
                "account get none",
                """account set map {"b":1,"a":2} new""",
                "account delete map",
            ),
            service.account.calls,
        )
        assertEquals(listOf("shared list", "shared get map"), service.shared.calls)
        assertEquals(emptyList(), bench.device.calls)
    }

    @Test
    fun `previews and guests stay on the device`() = runTest {
        val preview = PlayGame(id = "link_1", title = "Draft", online = true, isPreview = true)
        val signedIn = FakeService()
        for ((bench, hasShared) in listOf(
            SessionBench(this, service = FakeService(hasAccount = false)) to true,
            SessionBench(this, game = preview, service = signedIn) to false,
            SessionBench(this, service = null) to false,
        )) {
            bench.connect()
            assertTrue(bench.messages[0].endsWith(""""storageMode":"device"}"""))
            bench.command(1, "storage", """{"op":"list"}""")
            assertEquals(listOf("device list"), bench.device.calls)
            val shared = bench.command(2, "storage", """{"op":"sharedList"}""")
            assertEquals(result(2, """"result":[${if (hasShared) "{$meta}" else ""}]"""), shared)
        }
        assertEquals(emptyList(), signedIn.account.calls + signedIn.shared.calls)
    }

    @Test
    fun `only safe errors reach the game`() = runTest {
        val service = FakeService()
        val bench = SessionBench(this, service = service)
        bench.connect()
        val cases =
            listOf(
                PlayError("conflict", status = 409) to "conflict",
                PlayError("quota_exceeded") to "quota_exceeded",
                PlayError("internal_error", status = 500) to "storage_unavailable",
                PlayError("timeout") to "storage_unavailable",
                IllegalStateException("odd") to "storage_unavailable",
                CancellationException("a call that was cancelled by itself") to "storage_unavailable",
            )
        cases.forEachIndexed { index, (error, code) ->
            service.account.failure = error
            assertEquals(ack(index + 1, code), bench.command(index + 1, "storage", """{"op":"list"}"""))
        }
    }

    @Test
    fun `four at a time and twelve a second`() = runTest {
        val service = FakeService()
        val bench = SessionBench(this, service = service)
        bench.connect()

        fun list(id: Int) = bench.command(id, "storage", """{"op":"list"}""")

        fun worked(answer: String?) = answer != null && "result" in answer
        service.account.gate.hold()
        for (id in 1..4) list(id)
        assertEquals(ack(5, "rate_limited"), list(5))
        service.account.gate.release()
        for (id in 1..4) assertTrue(worked(bench.answer(id)))
        for (id in 6..12) assertTrue(worked(list(id)))
        assertEquals(ack(13, "rate_limited"), list(13))
        bench.settle()
        assertTrue(worked(list(14)))
    }

    @Test
    fun `an answer only reaches the room that asked`() = runTest {
        val (bench, room) = joined(roomFixture(audience = RoomAudience(scope = "s1")))
        val plans = """{"op":"list","scope":"room","collection":"plans","groupScope":"s1"}"""
        val coats = """{"op":"list","scope":"room","collection":"coats","groupScope":"s1"}"""
        assertTrue("result" in bench.command(1, "storage", plans).orEmpty())

        room.documents.gate.hold()
        bench.post(2, "storage", plans)
        bench.settle()
        assertEquals(2, room.documents.calls.size)
        room.change { it.withScope("s2") }
        bench.settle()
        room.documents.gate.release()
        assertEquals(ack(2, "group_changed"), bench.answer(2))
        assertEquals(ack(3, "group_changed"), bench.command(3, "storage", plans))
        // Other collections do not belong to a group.
        assertTrue("result" in bench.command(4, "storage", coats).orEmpty())

        room.change { it.copy(status = RoomSnapshot.Status.Reconnecting) }
        bench.settle()
        assertEquals(ack(5, "offline"), bench.command(5, "storage", coats))

        val account = checkNotNull(bench.service).account
        account.gate.hold()
        bench.post(6, "storage", """{"op":"list"}""")
        bench.settle()
        assertEquals(1, account.calls.size)
        bench.session.leaveRoom()
        account.gate.release()
        assertEquals(ack(6, "session_changed"), bench.answer(6))
    }
}
