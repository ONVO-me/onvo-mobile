package me.onvo.feature.games.state

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StoreLayoutTest {
    @Test
    fun twoColumnsOnEveryPhone() {
        for (width in listOf(320, 360, 393, 412, 440)) {
            val layout = StoreLayout(width.dp)
            assertEquals(2, layout.columns, "$width")
            assertTrue(layout.hero < layout.content, "The next poster shows its edge.")
            assertEquals(layout.content.value, (layout.cell * 2 + StoreLayout.Gutter).value, 0.01f)
        }
    }

    @Test
    fun largeTextGetsWholeRows() {
        assertEquals(1, StoreLayout(375.dp, hasLargeText = true).columns)
        assertEquals(2, StoreLayout(1024.dp, hasLargeText = true).columns)
    }

    @Test
    fun tabletsKeepAReadableWidth() {
        assertEquals(3, StoreLayout(834.dp).columns)
        val large = StoreLayout(1366.dp)
        assertEquals(1080f, large.content.value, 1f)
        assertEquals(4, large.columns)
        assertEquals(640.dp, large.hero)
    }

    @Test
    fun noMeasureIsNegativeBeforeTheFirstLayout() {
        val layout = StoreLayout(0.dp)
        val all = listOf(layout.cell, layout.hero, layout.rankedPage, layout.railCard, layout.roomCard, layout.content)
        assertTrue(all.all { it >= 0.dp })
    }
}
