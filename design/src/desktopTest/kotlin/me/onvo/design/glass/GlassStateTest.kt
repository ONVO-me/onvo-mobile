package me.onvo.design.glass

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
