package me.onvo.domain.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.questions.Question

private fun chat(
    peer: String,
    at: Int,
    message: String = "m",
) = InboxEntry.Direct(directRow(peer, at, message))

private fun group(
    id: String,
    at: Int,
) = InboxEntry.Group(groupRow(id, at))

private fun question(
    id: String,
    at: Int,
) = InboxEntry.Received(Question(id, at(at), "?"))

private fun slice(
    entries: List<InboxEntry>,
    hasMore: Boolean = false,
) = InboxSlice(entries, hasMore = hasMore, oldest = entries.lastOrNull()?.date)

class InboxMergerTest {
    @Test
    fun newestFirstAcrossSources() {
        val rows = InboxMerger.rows(listOf(slice(listOf(chat("1", 50), chat("2", 10))), slice(listOf(question("9", 30)))))
        assertEquals(listOf("direct:1", "question:9", "direct:2"), rows.map { it.id })
    }

    /** Nothing may ever appear above a row that was visible. */
    @Test
    fun loadingToTheEndOnlyAppends() {
        val all =
            listOf(
                (1000 downTo 1 step 7).map { chat("$it", it) },
                (995 downTo 1 step 31).map { group("$it", it) },
                (990 downTo 401 step 3).map { question("$it", it) },
            )
        val loaded = mutableListOf(5, 5, 5)
        var before = emptyList<String>()
        repeat(500) {
            val slices = all.mapIndexed { index, rows -> slice(rows.take(loaded[index]), hasMore = loaded[index] < rows.size) }
            val ids = InboxMerger.rows(slices).map { it.id }
            assertEquals(before, ids.take(before.size))
            before = ids
            InboxMerger.lagging(slices).forEach { loaded[it] += 5 }
        }
        assertEquals(all.sumOf { it.size }, before.size)
    }

    @Test
    fun aFailedSourceHoldsNothingBack() {
        val failed = slice(listOf(group("7", 90)), hasMore = true).copy(health = InboxSlice.Health.Failed)
        val slices = listOf(slice(listOf(chat("1", 50))), failed)
        assertEquals(listOf("group:7", "direct:1"), InboxMerger.rows(slices).map { it.id })
        assertEquals(emptyList(), InboxMerger.lagging(slices))
    }

    @Test
    fun aChatWithANewMessageIsOneRow() {
        val rows = InboxMerger.rows(listOf(slice(listOf(chat("1", 80, "b"), chat("1", 20, "a")))))
        assertEquals(listOf(at(80)), rows.map { it.date })
    }

    @Test
    fun twoSharesOfOnePersonAreTwoRows() {
        val shares = listOf(InboxEntry.Direct(directRow("1", 80, "b"), true), InboxEntry.Direct(directRow("1", 20, "a"), true))
        assertEquals(listOf("share:d:b", "share:d:a"), InboxMerger.rows(listOf(slice(shares))).map { it.id })
    }

    /** A filter can hide every loaded row. The list still has to read on. */
    @Test
    fun hiddenRowsStillCountForTheEnd() {
        assertEquals(listOf(0), InboxMerger.lagging(listOf(InboxSlice(emptyList(), hasMore = true, oldest = at(40)))))
    }
}

class InboxHoldTest {
    @Test
    fun newsWaitsWhileTheReaderIsFurtherDown() {
        val shown = listOf(chat("1", 50, "a"), chat("2", 40), chat("3", 30))
        val fresh = listOf(chat("3", 90, "new"), chat("4", 80), chat("1", 50, "a"), chat("2", 40))
        val held = InboxHold.apply(shown, fresh)
        assertTrue(held.hasNews)
        assertEquals(listOf("direct:1", "direct:2", "direct:3"), held.rows.map { it.id })
        assertEquals(at(30), held.rows.last().date)
    }

    @Test
    fun olderPagesAndRemovedRowsShowAtOnce() {
        val held = InboxHold.apply(listOf(chat("1", 50), chat("2", 40)), listOf(chat("2", 40), chat("5", 10)))
        assertFalse(held.hasNews)
        assertEquals(listOf("direct:2", "direct:5"), held.rows.map { it.id })
    }
}

class InboxPreviewTest {
    private val room = GameRef("slipstream", GameShareKind.Room, room = "r", title = "Slipstream")

    private fun preview(
        last: ChatMessage,
        isShare: Boolean = false,
    ) = InboxPreview.of(InboxEntry.Direct(directRow("2", 1, last = last), isShare), me = "1")

    @Test
    fun removedHasNoNameInFront() =
        assertEquals(InboxPreview(InboxPreview.Voice.None, InboxPreview.Line.Removed), preview(message("m", "1", null, removed = true)))

    @Test
    fun ownMessageAndTheirs() {
        assertEquals(
            InboxPreview(InboxPreview.Voice.Own, InboxPreview.Line.Text("Hi there")),
            preview(message("m", "1", "Hi\nthere")),
        )
        assertEquals(InboxPreview(InboxPreview.Voice.None, InboxPreview.Line.Text("Hi")), preview(message("m", "2", "Hi")))
    }

    @Test
    fun cards() {
        val card = InboxPreview.Line.Game(GameShareKind.Room, "Slipstream")
        assertEquals(card, preview(message("m", body = null, game = room)).line)
        for (caption in listOf("Join my room", "انضم إلى غرفتي", "Let’s play together", "Try this game")) {
            assertEquals(card, preview(message("m", body = caption, game = room)).line, caption)
        }
        val own = message("m", body = "Rematch?", game = room)
        assertEquals(InboxPreview.Line.Text("Rematch?"), preview(own).line)
        assertEquals(card, preview(own, isShare = true).line)
    }

    @Test
    fun groups() {
        fun parts(last: ChatMessage?) = InboxPreview.of(InboxEntry.Group(groupRow("7", last = last, count = 6, sender = "Omar")), "1")
        assertEquals(InboxPreview.Voice.Named("Omar"), parts(message("m", "2")).voice)
        assertEquals(InboxPreview.Voice.Own, parts(message("m", "1")).voice)
        assertEquals(InboxPreview.Line.Members(6), parts(null).line)
    }

    @Test
    fun aHiddenQuestionLeaksNothing() {
        val entry = InboxEntry.Received(Question("3", at(1), "awful words", isFlagged = true))
        assertEquals(InboxPreview.Line.Hidden, InboxPreview.of(entry, "1").line)
        assertFalse(InboxSearch.matches(entry, "awful", "Anonymous"))
        assertTrue(InboxSearch.matches(entry, "anon", "Anonymous"))
    }

    @Test
    fun search() {
        val entry = InboxEntry.Direct(directRow("2", 1, last = message("m", body = "Rematch à deux?", game = room)))
        for (query in listOf("USER2", "@user", "rematch", "SLIP", " ", "a deux")) {
            assertTrue(InboxSearch.matches(entry, query, ""), query)
        }
        assertFalse(InboxSearch.matches(entry, "maya", ""))
    }
}
