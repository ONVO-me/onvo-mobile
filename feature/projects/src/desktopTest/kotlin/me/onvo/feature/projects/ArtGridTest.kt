package me.onvo.feature.projects

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.feature.projects.editors.ArtGrid
import me.onvo.feature.projects.editors.clipped

class ArtGridTest {
    private val grid = ArtGrid(width = 330f, columns = 2, spacing = 10f, title = 50f, aspect = 2f)

    @Test
    fun theCoverIsWideAndTheOthersStandInColumns() {
        assertEquals(165f, grid.place(0).height)
        assertEquals(Offset(0f, 215f), grid.place(1).topLeft)
        assertEquals(Offset(170f, 215f), grid.place(2).topLeft)
        assertEquals(Offset(0f, 305f), grid.place(3).topLeft)
        assertEquals(385f, grid.height(4))
        assertEquals(0f, grid.height(0))
    }

    @Test
    fun theFingerChoosesThePlaceBelowOrTheNearestOne() {
        assertEquals(0, grid.indexAt(Offset(300f, 20f), 4))
        assertEquals(2, grid.indexAt(Offset(300f, 250f), 4))
        assertEquals(3, grid.indexAt(Offset(300f, 900f), 4))
        assertEquals(0, grid.indexAt(Offset(-50f, -50f), 1))
    }

    @Test
    fun aTextIsNeverCutThroughALetter() {
        assertEquals("ab", "abc".clipped(2))
        assertEquals("a", "a😀".clipped(2))
        assertEquals("a😀", "a😀".clipped(3))
    }
}
