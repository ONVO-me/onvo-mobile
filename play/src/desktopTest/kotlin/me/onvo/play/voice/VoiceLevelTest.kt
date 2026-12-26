package me.onvo.play.voice

import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceLevelTest {
    @Test
    fun `a quiet room is still`() {
        val level = VoiceLevel()
        level.hear(0.009)
        assertEquals(0.0, level.value)
    }

    @Test
    fun `it rises at once and falls slowly`() {
        val level = VoiceLevel()
        level.hear(0.5)
        assertEquals(1.0, level.value)
        val fall =
            List(5) {
                level.hear(0.0)
                level.value
            }
        assertEquals(listOf(0.75, 0.5, 0.25, 0.0, 0.0), fall)
    }

    @Test
    fun `louder is higher`() {
        val values = listOf(0.012, 0.025, 0.06, 0.14).map { energy -> VoiceLevel().apply { hear(energy) }.value }
        assertEquals(values.sorted(), values)
        assertEquals(4, values.toSet().size)
    }
}
