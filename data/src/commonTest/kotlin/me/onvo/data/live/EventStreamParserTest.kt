package me.onvo.data.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import me.onvo.data.live.EventStreamParser.Output
import me.onvo.domain.live.AccountTopics

class EventStreamParserTest {
    private fun parse(
        vararg portions: ByteArray,
        limit: Int = 64 * 1024,
    ): List<Output> {
        val parser = EventStreamParser(limit)
        return portions.flatMap(parser::feed)
    }

    private fun event(
        data: String,
        name: String = "message",
        id: String? = null,
    ) = Output.Event(ServerEvent(data, name, id))

    /** Every way to cut the text into two parts, and every byte by itself, means the same. */
    @Test
    fun cutsAnywhere() {
        val text = "\uFEFF: hi\r\nretry: 1500\r\nevent: a\rdata: مرحبا\ndata:  two\r\nid: 7\r\n\r\ndata\n\n:\n\rdata:x\n\n"
        val bytes = text.encodeToByteArray()
        val whole =
            listOf(
                Output.Comment("hi"),
                Output.Retry(1500.milliseconds),
                event("مرحبا\n two", "a", "7"),
                event(""),
                Output.Comment(""),
                event("x"),
            )
        assertEquals(whole, parse(bytes))
        assertEquals(whole, parse(*bytes.map { byteArrayOf(it) }.toTypedArray()))
        for (cut in 0..bytes.size) {
            assertEquals(whole, parse(bytes.copyOfRange(0, cut), byteArrayOf(), bytes.copyOfRange(cut, bytes.size)), "cut at $cut")
        }
    }

    @Test
    fun whatIsNoEvent() {
        val text = "event: a\nid: 3\n\nfoo: bar\nretry: soon\nretry: -1\ndata: cut off"
        assertEquals(emptyList(), parse(text.encodeToByteArray()))
    }

    @Test
    fun tooLong() {
        assertFailsWith<EventStreamParser.TooLong> { parse(("data: " + "x".repeat(100)).encodeToByteArray(), limit = 50) }
        assertFailsWith<EventStreamParser.TooLong> { parse("data: 123456789\n".repeat(10).encodeToByteArray(), limit = 50) }
        assertEquals(10, parse("data: 123456789\n\n".repeat(10).encodeToByteArray(), limit = 50).size)
    }

    @Test
    fun rulesOfTheAccount() {
        fun read(text: String): List<AccountEvent> {
            val reader = AccountEventReader()
            return parse(text.encodeToByteArray()).mapNotNull(reader::read)
        }
        val ready = "event:ready\ndata:30\nid:0\n\n"
        assertEquals(
            listOf(
                AccountEvent.Ready(30.seconds),
                AccountEvent.Alive,
                AccountEvent.Changed(AccountTopics.DirectMessages),
                AccountEvent.Alive,
                AccountEvent.Alive,
            ),
            read("$ready:0\n\nevent:change\ndata:33\nid:1\n\nevent:later\ndata:x\nid:2\n\n:2\n\n"),
        )
        assertFailsWith<AccountEventReader.Gap>("a lost event") { read(ready + "event:change\ndata:1\nid:2\n\n") }
        assertFailsWith<AccountEventReader.Gap>("a lost event before silence") { read("$ready:4\n\n") }
        assertFailsWith<AccountEventReader.Unexpected>("not ready") { read("event:change\ndata:1\nid:0\n\n") }
        assertFailsWith<AccountEventReader.Unexpected> { read(ready + "event:counts\ndata:[1,2]\nid:1\n\n") }
    }
}
