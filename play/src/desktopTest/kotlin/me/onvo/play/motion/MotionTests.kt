package me.onvo.play.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.play.json.JSONValue
import me.onvo.play.json.Vectors
import me.onvo.play.json.get
import me.onvo.play.json.items
import me.onvo.play.json.text

@OptIn(ExperimentalStdlibApi::class)
class MotionTests {
    @Test
    fun outgoingPacketsMatchTheJavaScriptWriter() {
        Vectors.load("motion")["upstream"].items.forEachIndexed { number, sequence ->
            val writer = MotionWriter()
            sequence.items.forEachIndexed { step, item ->
                val packet = writer.encode(item[0].text, JSONValue.parse(item[1].text), item[2].string, item[3].bool == true)
                assertEquals(item[4].string, packet?.toHexString(), "sequence $number, step $step: ${item[1].text}")
            }
        }
    }

    @Test
    fun incomingPacketsMatchTheJavaScriptReader() {
        Vectors.load("motion")["downstream"].items.forEachIndexed { number, sequence ->
            val reader = MotionReader()
            val received = ArrayList<List<List<String>>>()
            var failed = false
            for (packet in sequence["packets"].items) {
                if (failed) break
                val batch = ArrayList<List<String>>()
                try {
                    reader.read(packet.text.hexToByteArray()) { batch += listOf(it.from, it.name, it.data.text) }
                } catch (_: MotionError) {
                    failed = true
                }
                received += batch
            }
            assertEquals(sequence["failed"]?.bool, failed, "sequence $number")
            val expected = sequence["received"].items.map { batch -> batch.items.map { sample -> sample.items.map { it.text } } }
            assertEquals(expected, received, "sequence $number")
        }
    }
}
