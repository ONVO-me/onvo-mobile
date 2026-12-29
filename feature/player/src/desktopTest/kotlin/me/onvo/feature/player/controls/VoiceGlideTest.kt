package me.onvo.feature.player.controls

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceGlideTest {
    @Test
    fun restsAtZeroRisesQuicklyAndDecaysBackToRest() {
        val glide = VoiceGlide()
        assertTrue(glide.isResting)
        assertEquals(0.0, glide.value)

        glide.target = 1.0
        assertFalse(glide.isResting)
        glide.step(0.05)
        assertTrue(glide.value > 0.6, "Expected fast 45ms rise, got ${glide.value}")

        glide.target = 0.0
        repeat(80) { glide.step(0.033) }
        assertTrue(glide.isResting, "Expected glide to settle back to rest, got ${glide.value}")
        assertEquals(0.0, glide.value)
    }

    @Test
    fun voiceOverlayFrameCapIsApproximately30Fps() {
        assertEquals(33_333_333L, VOICE_FRAME_INTERVAL_NANOS)
    }
}
