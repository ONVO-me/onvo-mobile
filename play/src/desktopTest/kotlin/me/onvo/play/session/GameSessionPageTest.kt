package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.GamePanelRequest
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.SessionEvent
import me.onvo.play.json.JSONValue

/** The page's side: starting, settings, playing alone, limits and hostile messages. */
class GameSessionPageTest {
    @Test
    fun `the first view mounts the game and ready is heard once`() = runTest {
        val bench = SessionBench(this, save = json("""{"level":2}"""))
        bench.session.setSound(false)
        bench.session.setLook(x = -0.4, y = 1.0)
        bench.session.setGraphics(mapOf("resolution" to GraphicsValue.Choice("low"), "secret" to GraphicsValue.Flag(true)))
        bench.session.setFocus(true)
        bench.connect("""{"type":"ready","hasLook":true,"graphics":["resolution","fps",7,"${"x".repeat(24)}"]}""")
        bench.session.receive("""{"type":"ready","hasLook":false}""", gesture = false)
        bench.session.receive("""{"type":"failure"}""", gesture = false)
        val messages = bench.settle()
        assertEquals(listOf<SessionEvent>(SessionEvent.Ready(hasLook = true, graphics = listOf("resolution", "fps"))), bench.app)
        assertTrue(
            messages[0].startsWith("""{"type":"view","payload":{"session":"id-2","roomId":null,"connection":"solo","""),
            messages[0],
        )
        val end = ""","data":{"level":2},"version":0,"online":false,"connected":true},"storageMode":"account"}"""
        assertTrue(messages[0].endsWith(end), messages[0])
        assertEquals(
            listOf(
                """{"type":"graphics","settings":{"resolution":"low"}}""",
                """{"type":"sound","enabled":false}""",
                """{"type":"look","x":-1,"y":1}""",
                """{"type":"focus","active":true}""",
            ),
            messages.drop(1),
        )
    }

    @Test
    fun `settings are told once and only to a running game`() = runTest {
        val bench = SessionBench(this)
        bench.session.setSound(true)
        bench.connect()
        val count = bench.messages.size
        bench.session.setSound(true)
        bench.session.setLook(1.0, 1.0)
        bench.session.setGraphics(mapOf("fps" to GraphicsValue.Flag(true)))
        val insets = GameViewport.Insets(top = 58.2, right = 0.0, bottom = 34.0, left = -1.0)
        val viewport = GameViewport(width = 390.4, height = 844.0, insets = insets, layout = PlayGame.Layout.Immersive)
        bench.session.setViewport(viewport)
        bench.session.setViewport(viewport)
        assertEquals(
            listOf(
                """{"type":"viewport","payload":{"width":390,"height":844,"insets":{"top":59,"bottom":34,"left":0,"right":0},""" +
                    """"layout":"immersive","fullscreen":true,"collapsed":false}}""",
            ),
            bench.settle().drop(count),
        )
    }

    @Test
    fun `a game that fails to start`() = runTest {
        val bench = SessionBench(this)
        bench.session.pageConnected()
        bench.session.receive("""{"id":1,"type":"save","session":"id-2","payload":1,"version":0}""", gesture = false)
        bench.session.receive("""{"type":"failure"}""", gesture = false)
        bench.session.receive("""{"type":"ready"}""", gesture = false)
        bench.settle()
        assertEquals(listOf<SessionEvent>(SessionEvent.Failed), bench.app)
        // The next page starts clean.
        bench.connect()
        assertEquals(listOf(SessionEvent.Failed, SessionEvent.Ready(false, emptyList())), bench.app)
        assertTrue(bench.solo.writes.isEmpty())
    }

    @Test
    fun `solo saves have versions`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        assertFalse(bench.session.hasSoloSave())
        assertEquals(ack(1), bench.command(1, "save", """{"b":1,"a":2}""", ""","version":0"""))
        assertEquals(
            """{"b":1,"a":2}""",
            bench.views
                .last()["data"]
                ?.raw
                ?.text,
        )
        assertEquals(1, bench.views.last()["version"]?.int)
        // The view comes first, so the game's promise resolves with the new state in place.
        assertEquals(ack(1), bench.messages.last())
        assertTrue(""""type":"view"""" in bench.messages[bench.messages.size - 2])

        assertEquals(ack(2, "stale_version"), bench.command(2, "save", "{}", ""","version":0"""))
        assertEquals(ack(3, "too_large"), bench.command(3, "save", null, ""","version":1"""))
        assertEquals(ack(4), bench.command(4, "save", "\"${"é".repeat(4095)}\"", ""","version":1"""))
        assertEquals(ack(5, "too_large"), bench.command(5, "save", "\"${"é".repeat(4096)}\"", ""","version":2"""))
        assertEquals(ack(6, "offline"), bench.command(6, "event", """{"data":1}"""))
        bench.session.close()
        assertEquals(8192, bench.solo.saved?.byteCount, "the last save is written before closing")
    }

    @Test
    fun `closing waits for the last write and skips those between`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        bench.solo.gate.hold()
        for (id in 1..5) assertEquals(ack(id), bench.command(id, "save", "$id", ""","version":${id - 1}"""))
        val closing = bench.start { bench.session.close() }
        assertFalse(closing.isCompleted)
        bench.solo.gate.release()
        closing.join()
        assertEquals(listOf("1", "5"), bench.solo.writes)
        // A second end is no other one.
        bench.session.close()
    }

    @Test
    fun `a saved null is no save`() = runTest {
        for (save in listOf("null", "0")) {
            val bench = SessionBench(this, save = json("null"))
            bench.connect()
            assertFalse(bench.session.hasSoloSave())
            bench.command(1, "save", save, ""","version":0""")
            assertEquals(save == "0", bench.session.hasSoloSave())
            assertEquals(1, bench.views.last()["version"]?.int)
        }
    }

    @Test
    fun `a reset keeps the old page from saving again`() = runTest {
        val bench = SessionBench(this, save = json("5"))
        bench.connect()
        val old = bench.session.sessionID
        bench.session.resetSoloSave()
        bench.session.receive("""{"id":1,"type":"save","session":"$old","payload":6,"version":0}""", gesture = false)
        assertEquals(ack(1, "session_changed"), bench.answer(1))
        assertFalse(bench.session.hasSoloSave())
        assertNull(bench.solo.saved)
        bench.session.pageConnected()
        bench.settle()
        assertEquals(2, bench.views.size)
        assertEquals(JSONValue.Null, bench.views.last()["data"])
        assertEquals(0, bench.views.last()["version"]?.int)
    }

    @Test
    fun `commands per second`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        for (id in 1..50) bench.post(id, "nonsense", null)
        assertEquals(ack(48, "invalid_command"), bench.answer(48))
        assertEquals(ack(49, "rate_limit"), bench.answer(49))
        bench.settle()
        assertEquals(ack(51, "invalid_command"), bench.command(51, "nonsense", null))
    }

    @Test
    fun `hostile messages are harmless`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        val count = bench.messages.size
        val deep = "[".repeat(100_000) + "]".repeat(100_000)
        val hostile =
            listOf(
                "",
                "null",
                "7",
                "[]",
                "\"ready\"",
                "{",
                "{}",
                "{}{}",
                """{"type":7,"id":"1"}""",
                """{"type":null}""",
                """{"id":9007199254740992,"type":"save"}""",
                """{"id":1e999,"type":"save"}""",
                """{"id":1.5,"type":"save"}""",
                """{"id":-1e400}""",
                """{"id":[1]}""",
                """{"id":NaN}""",
                deep,
                """{"type":"positions","session":"id-2","positions":$deep}""",
                """{"type":"signal","session":"id-2","payload":$deep,"to":$deep}""",
                """{"type":"profile","session":"id-2","seat":{}}""",
                """{"type":"sync","session":{"a":1},"name":[],"payload":1}""",
                "\u0000\uFFFF",
                """{"type":"room"}""",
                """{"id":7,"type":"save","pad":"${"x".repeat(PageInbox.MaxMessageBytes)}"}""",
            )
        for (text in hostile) bench.session.receive(text, gesture = true)
        assertEquals(emptyList(), bench.settle().drop(count))
        assertEquals(1, bench.app.size)

        val odd =
            listOf(
                listOf("save", "1", ""","version":"0"""", "stale_version"),
                listOf("save", "1", ""","version":1e999""", "stale_version"),
                listOf("save", "1", "", "stale_version"),
                listOf("storage", null, "", "invalid_command"),
                listOf("storage", "[]", "", "invalid_command"),
                listOf("storage", """{"op":7}""", "", "invalid_command"),
                listOf("storage", """{"op":"get","key":{}}""", "", "validation_failed"),
            )
        odd.forEachIndexed { index, (type, payload, extra, code) ->
            assertEquals(ack(index + 1, code), bench.command(index + 1, type.orEmpty(), payload, extra.orEmpty()))
        }
    }

    @Test
    fun `panels need a touch and a focused game`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        val session = bench.session.sessionID

        fun ask(
            type: String,
            gesture: Boolean = true,
            from: String = session,
        ) = bench.session.receive("""{"type":"$type","session":"$from","seat":"other"}""", gesture)
        ask("room", gesture = false)
        ask("room", from = "old")
        ask("profile")
        bench.session.setFocus(false)
        ask("chat")
        bench.settle()
        assertEquals(1, bench.app.size)
        bench.session.setFocus(true)
        ask("room")
        ask("chat")
        bench.settle()
        assertEquals(listOf(SessionEvent.Panel(GamePanelRequest.Room), SessionEvent.Panel(GamePanelRequest.Chat)), bench.app.drop(1))

        val offline = SessionBench(this, game = PlayGame(id = "moss", title = "Moss"))
        offline.connect()
        offline.session.receive("""{"type":"room","session":"id-2"}""", gesture = true)
        offline.settle()
        assertEquals(1, offline.app.size)
    }

    @Test
    fun `a new page gets nothing of the old one`() = runTest {
        val bench = SessionBench(this, service = FakeService(hasAccount = false))
        bench.connect()
        bench.device.gate.hold()
        bench.post(1, "storage", """{"op":"list"}""")
        bench.settle()
        assertEquals(1, bench.device.calls.size)
        // Still on its way when the page goes.
        bench.session.receive("""{"id":2,"type":"nonsense"}""", gesture = false)
        bench.session.pageLost()
        bench.session.setSound(false)
        bench.session.pageConnected()
        bench.device.gate.release()
        val count = bench.settle().size
        assertEquals(2, bench.views.size)
        assertFalse(bench.messages.any { """"ack"""" in it })
        bench.session.receive("""{"type":"ready"}""", gesture = false)
        assertEquals(listOf("""{"type":"sound","enabled":false}"""), bench.settle().drop(count))
    }

    @Test
    fun `calls take effect in their order`() = runTest {
        val bench = SessionBench(this)
        bench.connect()
        val count = bench.messages.size
        for (isOn in listOf(true, false, true, false)) bench.session.setFocus(isOn)
        assertEquals(
            listOf(true, false, true, false).map { """{"type":"focus","active":$it}""" },
            bench.settle().drop(count),
        )
    }

    @Test
    fun `nothing happens after the end`() = runTest {
        val room = FakeRoom(roomFixture())
        val bench = SessionBench(this)
        bench.connect()
        bench.session.close()
        val events = bench.app.size
        val messages = bench.messages.size
        bench.session.pageConnected()
        bench.session.setFocus(true)
        bench.session.receive("""{"type":"ready"}""", gesture = false)
        bench.enter(room)
        bench.settle()
        assertEquals(events, bench.app.size)
        assertEquals(messages, bench.messages.size)
        assertEquals(emptyList(), room.calls)
        assertNull(bench.session.currentRoom())
    }
}
