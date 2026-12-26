package me.onvo.play.json

import java.math.BigDecimal
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class JSONTests {
    @Test
    fun writesTheSameTextAsJavaScript() {
        for (pair in Vectors.load("json")["roundTrips"].items) {
            val input = pair[0].text
            val expected = pair[1].text
            assertEquals(expected, JSONValue.parse(input).raw.text, input)
            // Text from an encoder is already canonical, so reading it again changes nothing.
            assertEquals(expected, JSONValue.parse(expected).raw.text)
            RawJSON.validating(input)
        }
    }

    @Test
    fun countsStringLengthLikeJavaScript() {
        for (pair in Vectors.load("json")["lengths"].items) {
            val value = JSONValue.parse(pair[0].text) as JSONValue.String
            assertEquals(pair[1].int, value.value.utf16Count, pair[0].text)
        }
    }

    @Test
    fun refusesWhatJavaScriptRefuses() {
        for (item in Vectors.load("json")["invalid"].items) {
            assertFailsWith<JSONError>(item.text) { JSONValue.parse(item.text) }
            assertFailsWith<JSONError>(item.text) { RawJSON.validating(item.text) }
            assertFailsWith<JSONError>(item.text) { JSONSlices("{\"a\":" + item.text + "}") }
        }
    }

    @Test
    fun stringsConvertBothWays() {
        for (text in listOf("", "plain", "\"\\/\n\r\t\b\u000C\u0000\u001f", "é 漢 😀 \u2028", "e\u0301", "a\ud83d", "\ude00\ud83d!")) {
            assertEquals(text, JSONString(text).value)
            assertEquals(text, JSONValue.parse(RawJSON.of(text).text).string)
        }
        assertEquals("\"a\\ud83d\"", RawJSON.of("a\ud83d").text)
        assertNotEquals(JSONString("é"), JSONString("e\u0301"), "JavaScript compares code units")
    }

    @Test
    fun halfASurrogatePairBecomesItsEscape() {
        // The text goes over the network as UTF-8, which would turn the half into another character.
        assertEquals("{\"a\":\"x\\ud83d\"}", RawJSON.validating("{\"a\":\"x\ud83d\"}").text)
        assertEquals("[\"\\ude00😀\"]", RawJSON.validating("[\"\ude00😀\"]").text)
        assertEquals("\"\\ud83d\"", JSONValue.parse("\"\ud83d\"").raw.text)
        assertEquals("\"😀\"", JSONValue.parse("\"\\ud83d\\ude00\"").raw.text)
        assertFailsWith<JSONError> { RawJSON.validating("\ud83d") }
    }

    @Test
    fun limits() {
        val deep = "[".repeat(10) + "]".repeat(10)
        RawJSON.validating(deep, maxDepth = 10)
        assertFailsWith<JSONError.TooDeep> { RawJSON.validating(deep, maxDepth = 9) }
        assertFailsWith<JSONError.TooDeep> { JSONValue.parse(deep, maxDepth = 9) }
        assertFailsWith<JSONError.TooLarge> { RawJSON.validating(deep, maxBytes = 19) }
        assertFailsWith<JSONError.TooLarge> { RawJSON.validating("\"éé\"", maxBytes = 5) }
        RawJSON.validating("\"éé\"", maxBytes = 6)
    }

    @Test
    fun validatedTextIsKeptAsItIs() {
        assertEquals("{\"b\": 1.0, \"a\":-0}", RawJSON.validating("{\"b\": 1.0, \"a\":-0}").text)
        assertEquals("[1]", RawJSON.validating(" \n[1] ").text)
    }

    @Test
    fun slicesKeepTheSourceText() {
        val slices = JSONSlices(""" {"type":"event", "data" : {"b":1.0,"a":[ 1e2 ]} ,"data2":"\u0061","type":"last"} """)
        assertEquals("""{"b":1.0,"a":[ 1e2 ]}""", slices["data"]?.text)
        assertEquals("\"\\u0061\"", slices["data2"]?.text)
        assertEquals("last", slices.string("type"))
        assertNull(slices["missing"])
        assertFailsWith<JSONError> { JSONSlices("[]") }
        assertEquals(listOf("1", "{\"a\":2}"), RawJSON.trusted("[1, {\"a\":2} ]").elements().map { it.text })
        assertEquals(emptyList(), RawJSON.trusted("[]").elements())
    }

    @Test
    fun veryDeepPayloadsAreCutOutSafely() {
        val deep = "[".repeat(200_000) + "]".repeat(200_000)
        assertEquals(400_000, JSONSlices("{\"data\":$deep}")["data"]?.byteCount)
    }

    @Test
    fun buildsObjectsInOrderAndLeavesOutNull() {
        val value =
            RawJSON.objectOf("a" to null, "z" to RawJSON.of(1), "b\"" to null, "c" to RawJSON.of("x\"y"), "d" to RawJSON.Null)
        assertEquals("""{"z":1,"c":"x\"y","d":null}""", value.text)
        assertEquals("{}", RawJSON.objectOf().text)
        assertEquals("[true,0.5]", RawJSON.arrayOf(listOf(RawJSON.of(true), RawJSON.of(0.5))).text)
    }

    @Test
    fun readsWholeNumbersOnlyWhenExact() {
        assertEquals(9_007_199_254_740_991, JSONValue.parse("9007199254740991").long)
        assertNull(JSONValue.parse("9007199254740993").long)
        assertNull(JSONValue.parse("9007199254740991").int)
        assertNull(JSONValue.parse("1e300").int)
        assertNull(JSONValue.parse("1.5").int)
        assertNull(JSONValue.parse("1e999").double)
    }

    /** The JDK of this machine writes the shortest digits. Android does not, so the engine has its own. */
    @Test
    fun writesTheShortestDigitsOfAnyNumber() {
        val random = Random(7)
        repeat(400_000) { round ->
            val value =
                when (round % 4) {
                    0 -> Double.fromBits(random.nextLong())
                    1 -> random.nextFloat().toDouble() * 100
                    2 -> random.nextDouble() * 1000
                    else -> random.nextInt(1_000_000) / 1000.0
                }
            if (value.isFinite()) assertShortest(value)
        }
        for (exponent in 1..2046) {
            val power = Double.fromBits(exponent.toLong() shl 52)
            assertShortest(power)
            assertShortest(Math.nextUp(power))
            assertShortest(Math.nextDown(power))
        }
        assertEquals("5e-324", RawJSON.of(5e-324).text)
        assertEquals("1e-323", RawJSON.of(1e-323).text)
        assertEquals("2e-44", RawJSON.of(2.0E-44).text)
    }

    private fun assertShortest(value: Double) {
        val text = RawJSON.of(value).text
        assertEquals(value + 0.0, text.toDouble(), "$value became $text")
        // Java always writes two digits, also where one is enough.
        if (Math.abs(value) >= 1e-300) {
            assertEquals(0, BigDecimal(text).compareTo(BigDecimal(value.toString())), "$value became $text")
        }
        val digits =
            text
                .substringBefore('e')
                .filter { it in '1'..'9' || it == '0' }
                .trim('0')
                .length
        assert(digits <= 17)
    }
}
