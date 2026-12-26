package me.onvo.shared.tools.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WaveformTest {
    @Test
    fun `any length becomes the same number of bars`() {
        for (count in listOf(1, 3, 47, 48, 49, 1000, 10_000)) {
            val bars = Waveform.of(List(count) { (it % 10) / 10f + 0.05f })
            assertEquals(Waveform.BARS, bars.size, "$count")
            assertTrue(bars.all { it in 0f..1f }, "$count")
        }
        assertEquals(0, Waveform.of(emptyList()).size)
    }

    @Test
    fun `a short loud sound stays visible`() {
        val levels = MutableList(4_800) { 0.1f }.apply { this[2_405] = 0.9f }
        val bars = Waveform.of(levels)
        assertEquals(1f, bars[24])
        assertTrue(bars[23] < 0.2f)
    }

    @Test
    fun `a quiet voice fills the height and a silent room does not`() {
        assertEquals(1f, Waveform.of(List(100) { if (it == 50) 0.5f else 0.2f }).max())
        assertTrue(Waveform.of(List(100) { 0.05f }).max() < 0.2f)
    }

    @Test
    fun `times read like on a clock`() {
        assertEquals("0:00", playTime(-5))
        assertEquals("0:09", playTime(9_999))
        assertEquals("1:05", playTime(65_000))
        assertEquals("61:01", playTime(3_661_000))
    }
}
