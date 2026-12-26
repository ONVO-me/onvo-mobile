package me.onvo.data.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

class JsonRowTest {
    private enum class Kind { Post, StoryReply }

    private fun row(text: String) = JsonRow(ApiJson.parseToJsonElement(text) as JsonObject)

    @Test
    fun numbersAndTextsAreForgiving() {
        val row = row("""{"a":12,"b":"12","c":12.0,"d":"x","e":null,"f":1,"g":"true","h":"","i":[1],"j":1e400}""")
        assertEquals(listOf("12", "12", "12", "x", null, null, null), listOf("a", "b", "c", "d", "e", "h", "nothing").map(row::id))
        assertEquals(listOf(12L, 12L, 12L, null, null), listOf("a", "b", "c", "d", "i").map(row::long))
        assertEquals(true, row.flag("f"))
        assertEquals(true, row.flag("g"))
        assertNull(row.flag("d"))
        assertNull(row.text("h"))
        assertEquals("", row.string("h"))
        assertNull(row.double("j"))
        assertFalse("e" in row)
        assertFalse("nothing" in row)
    }

    @Test
    fun anUnknownValueIsMissing() {
        val row = row("""{"a":"story_reply","b":"hologram","c":"2026-12-25T04:00:00.000Z","d":"soon"}""")
        assertEquals(Kind.StoryReply, row.enum<Kind>("a"))
        assertNull(row.enum<Kind>("b"))
        assertEquals(1_798_171_200L, row.date("c")?.epochSeconds)
        assertNull(row.date("d"))
    }

    @Test
    fun oneBrokenRowDoesNotCostTheList() {
        val row = row("""{"items":[{"id":1},{},null,"x",{"id":{"a":1}},{"id":"2"}],"tags":["a",1,null,""]}""")
        assertEquals(listOf("1", "2"), row.list("items") { it.id("id") ?: it.missing("id") })
        assertEquals(listOf("a", "1"), row.texts("tags"))
        assertEquals(emptyList(), row.list("nothing") { it })
    }

    @Test
    fun aBodyLeavesOutWhatIsNull() {
        val body = jsonBody("a" to 1, "b" to null, "c" to JsonNull, "d" to listOf("x", 2, true), "e" to mapOf("f" to 1.5))
        assertEquals("""{"a":1,"c":null,"d":["x",2,true],"e":{"f":1.5}}""", body.toString())
    }
}
