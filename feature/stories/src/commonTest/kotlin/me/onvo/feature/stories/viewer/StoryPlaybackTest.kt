package me.onvo.feature.stories.viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoryPlaybackTest {
    private fun player(
        start: String,
        vararg ids: String,
    ) = StoryPlayback.of(ids.map { StoryStop(it, it.take(1)) }, start)

    private fun rules(
        skipped: Set<String> = emptySet(),
        seen: Set<String> = emptySet(),
    ) = object : StoryPlayback.Rules {
        override fun skips(id: String) = id in skipped

        override fun isSeen(id: String) = id in seen
    }

    private val none = StoryPlayback.Rules.None

    @Test
    fun `time starts with the picture`() {
        var player = player("a", "a", "b", "c")
        assertEquals(0f, player.progress(5_000))
        player = player.ready("b", 5_000)
        assertFalse(player.isRunning, "the picture of another story")
        player = player.ready("a", 5_000)
        assertEquals(0.5f, player.progress(8_800), 0.001f)
    }

    @Test
    fun `it goes on when the last reason is gone`() {
        var player = player("a", "a", "b").ready("a", 0)
        player = player.set(StoryPause.Sheet, true, 2_000).set(StoryPause.Hold, true, 2_000)
        player = player.set(StoryPause.Sheet, false, 60_000)
        assertFalse(player.isRunning)
        player = player.set(StoryPause.Hold, false, 62_000)
        assertTrue(player.isRunning)
        assertEquals(5_600, player.remaining(62_000))
        assertEquals(4_600, player.remaining(63_000))
    }

    @Test
    fun `the same pause twice changes nothing`() {
        val player = player("a", "a").ready("a", 0).set(StoryPause.Writing, true, 100)
        assertEquals(player, player.set(StoryPause.Writing, true, 900))
    }

    @Test
    fun `a picture that loads again stops the time where it was`() {
        var player = player("a", "a").ready("a", 0).waiting(3_000)
        assertEquals(4_600, player.remaining(50_000))
        player = player.ready("a", 50_000)
        assertEquals(4_500, player.remaining(50_100))
    }

    @Test
    fun `a swipe goes from person to person`() {
        val rules = rules(seen = setOf("a1"))
        var player = player("b1", "a1", "a2", "b1", "b2", "c1")
        assertEquals("a2", player.peekPreviousPerson(rules)?.id)
        player = player.previousPerson(0, rules)
        assertEquals("a2", player.current, "after what was seen")
        player = player.previousPerson(0, rules)
        assertEquals("a2", player.current, "nobody comes before")
        player = player.nextPerson(0, rules)
        assertEquals("b1", player.current)
        player = player.nextPerson(0, rules)
        assertEquals("c1", player.current)
        assertNull(player.peekNextPerson(rules))
        assertTrue(player.nextPerson(0, rules).isOver)
    }

    @Test
    fun `a swipe passes people who are gone`() {
        val rules = rules(skipped = setOf("b1"))
        var player = player("a1", "a1", "b1", "c1").nextPerson(0, rules)
        assertEquals("c1", player.current)
        player = player.previousPerson(0, rules)
        assertEquals("a1", player.current)
    }

    @Test
    fun `it steps and ends`() {
        var player = player("b", "a", "b", "c").next(0, none)
        assertEquals("c", player.current)
        player = player.ready("c", 0).next(10, none)
        assertTrue(player.isOver)
        assertFalse(player.isRunning)
    }

    @Test
    fun `back on the first starts again`() {
        val player = player("a", "a", "b").ready("a", 0)
        val again = player.back(3_000, none)
        assertEquals("a", again.current)
        assertEquals(0f, again.progress(3_000))
        assertTrue(again.isRunning)
        assertNotEquals(player.run, again.run)
    }

    @Test
    fun `it leaves out what has ended`() {
        val rules = rules(skipped = setOf("b"))
        var player = player("a", "a", "b", "c")
        assertEquals(listOf("c"), player.upcoming(rules))
        assertEquals("c", player.peekNext(rules)?.id)
        player = player.next(0, rules)
        assertEquals("c", player.current)
        assertEquals("a", player.previous(rules))
        assertEquals("a", player.back(0, rules).current)
    }

    @Test
    fun `the button holds the next story too and a drag does not`() {
        var player = player("a", "a", "b", "c").set(StoryPause.Button, true, 0).next(0, none).ready("b", 0)
        assertFalse(player.isRunning)
        player =
            player
                .set(StoryPause.Button, false, 0)
                .set(StoryPause.Drag, true, 0)
                .next(0, none)
                .ready("c", 0)
        assertTrue(player.isRunning)
    }

    @Test
    fun `somebody new starts after what was seen`() {
        val rules = rules(seen = setOf("a1", "b1"))
        var player = player("a2", "a1", "a2", "b1", "b2", "b3")
        assertEquals(listOf("a1", "a2"), player.series)
        assertEquals(1, player.placeInSeries)
        player = player.next(0, rules)
        assertEquals("b2", player.current)
        assertEquals(listOf("b1", "b2", "b3"), player.series)
        player = player.next(0, rules)
        assertEquals("b3", player.current)
        assertEquals("b1", player.back(0, rules).back(0, rules).current)
    }

    @Test
    fun `a story outside the order plays alone`() {
        val player = StoryPlayback.of(listOf(StoryStop("a", "1")), "x")
        assertEquals(listOf("x"), player.order.map { it.id })
        assertEquals(listOf("x"), player.series)
    }
}
