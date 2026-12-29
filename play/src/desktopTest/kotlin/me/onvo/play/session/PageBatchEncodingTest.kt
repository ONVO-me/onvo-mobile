package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals

class PageBatchEncodingTest {
    @Test
    fun encodesEmptySingleAndMultipleJsonMessagesInOrder() {
        assertEquals("[]", encodeGameMessageBatch(emptyList()))
        assertEquals("""[{"type":"ping"}]""", encodeGameMessageBatch(listOf("""{"type":"ping"}""")))
        val batch =
            listOf(
                """{"type":"tick","n":1}""",
                """{"type":"move","x":12.5,"y":-3.0}""",
                """{"type":"chat","text":"مرحبا 👋"}""",
            )
        assertEquals(batch.joinToString(",", "[", "]"), encodeGameMessageBatch(batch))
    }
}
