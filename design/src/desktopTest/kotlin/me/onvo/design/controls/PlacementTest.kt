package me.onvo.design.controls

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlacementTest {
    private val screen = IntSize(400, 800)
    private val menu = IntSize(240, 300)

    private fun place(
        anchor: Rect,
        size: IntSize = menu,
        isRtl: Boolean = false,
    ) = placeMenu(anchor, size, screen, margin = 8, gap = 8, isRtl = isRtl)

    @Test
    fun `a menu opens below its anchor and lines up with its side`() {
        assertEquals(IntOffset(152, 68), place(Rect(348f, 16f, 392f, 60f)).offset)
        assertEquals(IntOffset(8, 68), place(Rect(8f, 16f, 52f, 60f)).offset)
    }

    @Test
    fun `without room below it opens above`() {
        val placed = place(Rect(348f, 700f, 392f, 744f))
        assertEquals(700 - 8 - 300, placed.offset.y)
        assertEquals(1f, placed.origin.pivotFractionY)
    }

    @Test
    fun `without room on both sides it stays on the screen`() {
        val placed = place(Rect(0f, 300f, 400f, 500f), IntSize(240, 700))
        assertEquals(92, placed.offset.y)
    }

    @Test
    fun `a wide row opens the menu at its start`() {
        val row = Rect(0f, 100f, 400f, 180f)
        assertEquals(8, place(row).offset.x)
        assertEquals(400 - 240 - 8, place(row, isRtl = true).offset.x)
    }

    @Test
    fun `a menu higher than the screen starts at the margin`() {
        assertEquals(8, place(Rect(0f, 300f, 40f, 340f), IntSize(240, 900)).offset.y)
    }

    @Test
    fun `a sheet goes where the finger throws it`() {
        val anchors = SheetAnchors(full = 0f, half = 400f, hidden = 900f)
        assertEquals(400f, anchors.resting)
        assertEquals(400f, anchors.target(450f, 0f, canHide = true))
        assertEquals(0f, anchors.target(380f, -2_000f, canHide = true))
        assertEquals(900f, anchors.target(450f, 2_500f, canHide = true))
        assertEquals(400f, anchors.target(450f, 2_500f, canHide = false))
    }

    @Test
    fun `a bar shrinks on the way down and grows on the way up`() {
        val bar = TabBarState(threshold = 48f)

        fun scroll(by: Float) = bar.nestedScroll.onPostScroll(
            androidx.compose.ui.geometry
                .Offset(0f, by),
            androidx.compose.ui.geometry.Offset.Zero,
            androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput,
        )
        scroll(-30f)
        assertTrue(!bar.isMinimized)
        scroll(-30f)
        assertTrue(bar.isMinimized)
        scroll(20f)
        assertTrue(bar.isMinimized)
        scroll(40f)
        assertTrue(!bar.isMinimized)
    }
}
