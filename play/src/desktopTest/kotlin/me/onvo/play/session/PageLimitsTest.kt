package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageLimitsTest {
    private val limits = PageLimits()

    @Test
    fun `commands are counted per second`() {
        assertEquals(48, (0 until 60).count { limits.takeCommand(5000.0) })
        assertFalse(limits.takeCommand(5999.0))
        assertTrue(limits.takeCommand(6000.0))
    }

    @Test
    fun `movement refills thirty times a second`() {
        assertEquals(4, (0 until 10).count { limits.takeMotion(1000.0) })
        assertFalse(limits.takeMotion(1030.0))
        assertTrue(limits.takeMotion(1034.0))
        // A 120 Hz renderer ends up with 30 a second, evenly spread.
        val sent = (1..120).map { 10_000 + it * 1000.0 / 120 }.filter { limits.takeMotion(it) }
        assertTrue(sent.size in 32..34, "${sent.size}")
        assertTrue(sent.last() > 10_960)
    }

    @Test
    fun `positions are spaced`() {
        assertEquals(listOf(0.0, 80.0, 200.0), listOf(0.0, 40.0, 79.0, 80.0, 159.0, 200.0).filter { limits.takePositions(it) })
    }

    @Test
    fun `storage has a rate and a few slots`() {
        assertEquals(4, (0 until 6).count { limits.beginStorage(0.0) })
        repeat(4) { limits.endStorage() }
        val started = (0 until 10).count { limits.beginStorage(500.0).also { if (it) limits.endStorage() } }
        assertEquals(6, started, "refused calls count as well")
        assertTrue(limits.beginStorage(1000.0))
    }
}
