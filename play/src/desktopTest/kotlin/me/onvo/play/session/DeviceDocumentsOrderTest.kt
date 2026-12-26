package me.onvo.play.session

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.PlayGame
import me.onvo.play.storage.DeviceDocuments

class DeviceDocumentsOrderTest {
    @Test
    fun `documents on the device change in the order of the calls`() {
        val directory = Files.createTempDirectory("documents").toFile()
        try {
            repeat(200) { round ->
                val device = DeviceDocuments(directory, "$round")
                runBlocking(Dispatchers.Default) {
                    val session = GameSession(PlayGame(id = "moss", title = "Moss"), null, device, FakeSolo(null))
                    session.pageConnected()
                    session.receive("""{"type":"ready"}""", gesture = false)
                    session.currentRoom()
                    for (id in 1..4) {
                        val payload = """{"op":"set","key":"k","value":$id,"revision":null}"""
                        val head = """"id":$id,"type":"storage","session":"${session.sessionID}""""
                        session.receive("""{$head,"payload":$payload}""", gesture = false)
                    }
                    // The outbox belongs to the thread of the session.
                    val reader =
                        session.scope.async {
                            var answers = 0
                            while (answers < 4) {
                                answers +=
                                    session.outbox
                                        .take()
                                        .orEmpty()
                                        .count { "\"ack\"" in it }
                            }
                        }
                    withTimeout(20.seconds) { reader.await() }
                    session.close()
                    // The first call creates the document and the others conflict.
                    assertEquals("1", device.get("k")?.value?.text, "round $round")
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
