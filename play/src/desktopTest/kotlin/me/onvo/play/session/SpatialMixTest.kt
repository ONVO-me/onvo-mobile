package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpatialMixTest {
    private fun volume(
        listener: List<Double>?,
        speaker: List<Double>?,
        range: Double = 10.0,
    ) = SpatialMix.volume(listener, speaker, range)

    @Test
    fun `voices fade smoothly with distance`() {
        val me = listOf(0.0, 0.0)
        assertEquals(1.0, volume(me, listOf(0.0, 0.0)))
        assertEquals(0.5, volume(me, listOf(3.0, 4.0)))
        assertEquals(0.5, volume(listOf(0.0, 0.0, 5.0), me))
        assertEquals(0.0, volume(me, listOf(10.0, 0.0)))
        assertEquals(0.0, volume(me, listOf(1e300, 1e300)))
    }

    @Test
    fun `a speaker without a place is silent and a listener without one changes nothing`() {
        val me = listOf(0.0, 0.0)
        for (nowhere in listOf(null, emptyList(), listOf(1.0), listOf(1.0, Double.NaN), listOf(1.0, 2.0, 3.0, 4.0))) {
            assertEquals(0.0, volume(me, nowhere))
            assertNull(volume(nowhere, me))
        }
        assertNull(volume(me, me, range = 0.0))
        assertNull(volume(me, me, range = Double.NaN))
    }
}
