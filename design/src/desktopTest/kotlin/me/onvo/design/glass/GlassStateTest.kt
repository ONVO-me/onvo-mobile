package me.onvo.design.glass

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class GlassStateTest {
    @Test
    fun releaseLayersNotifiesAllRegisteredGlassViewersWithoutRemovingThem() {
        val state = GlassState()
        var releasedA = 0
        var releasedB = 0
        val viewerA =
            object : GlassViewer {
                override fun redraw() = Unit

                override fun releaseLayer() {
                    releasedA += 1
                }
            }
        val viewerB =
            object : GlassViewer {
                override fun redraw() = Unit

                override fun releaseLayer() {
                    releasedB += 1
                }
            }
        state.add(viewerA)
        state.add(viewerB)
        assertEquals(2, state.glassCount)

        state.releaseLayers()
        assertEquals(1, releasedA)
        assertEquals(1, releasedB)
        assertEquals(2, state.glassCount)
    }

    @Test
    fun redrawGlassPacesFastFlingTo30HzAndFlushesOnSettleOrForce() {
        val clock = TestTimeSource()
        val state = GlassState(clock)
        var redraws = 0
        state.add(
            object : GlassViewer {
                override fun redraw() {
                    redraws += 1
                }
            },
        )

        // First draw always invalidates immediately.
        assertTrue(state.redrawGlass(force = false))
        assertEquals(1, redraws)

        // Second draw 16 ms later (60 Hz fast fling) is coalesced/paced.
        clock += 16.milliseconds
        assertFalse(state.redrawGlass(force = false))
        assertEquals(1, redraws)

        // Third draw 32 ms after the first redraw passes the 30 Hz cadence threshold.
        clock += 16.milliseconds
        assertTrue(state.redrawGlass(force = false))
        assertEquals(2, redraws)

        // Slow drag (> 22 ms between draws) redraws at full rate.
        clock += 25.milliseconds
        assertTrue(state.redrawGlass(force = false))
        assertEquals(3, redraws)

        // Forced settle / layout update always invalidates immediately even 5 ms later.
        clock += 5.milliseconds
        assertTrue(state.redrawGlass(force = true))
        assertEquals(4, redraws)

        // Occluded scene suppresses all glass invalidations.
        state.isOccluded = true
        assertTrue(state.redrawGlass(force = true))
        assertEquals(4, redraws)
    }
}
