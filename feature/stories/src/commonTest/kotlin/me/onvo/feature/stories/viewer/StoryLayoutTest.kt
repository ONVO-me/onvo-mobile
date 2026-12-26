package me.onvo.feature.stories.viewer

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoryLayoutTest {
    @Test
    fun `a tall phone gives the card its full width`() {
        val layout = StoryLayout.of(DpSize(412.dp, 860.dp), 64.dp)
        assertEquals(412.dp, layout.card.width)
        assertEquals(412f * 16 / 9, layout.card.height.value, 0.1f)
        assertEquals(0.dp, layout.start)
        assertFalse(layout.hasArrows)
    }

    @Test
    fun `a short phone keeps the width and cuts the height`() {
        val layout = StoryLayout.of(DpSize(400.dp, 620.dp), 64.dp)
        assertEquals(DpSize(400.dp, 556.dp), layout.card)
    }

    @Test
    fun `a tablet centers the card between arrows`() {
        val layout = StoryLayout.of(DpSize(1200.dp, 800.dp), 80.dp)
        assertEquals(720.dp, layout.card.height)
        assertEquals((1200.dp - layout.card.width) / 2, layout.start)
        assertTrue(layout.hasArrows)
        assertFalse(layout.isBeside)
    }

    @Test
    fun `a phone on its side puts the bar next to a card of full height`() {
        val layout = StoryLayout.of(DpSize(860.dp, 380.dp), 64.dp)
        assertTrue(layout.isBeside)
        assertEquals(380.dp, layout.card.height)
        assertTrue(layout.bar >= 280.dp)
        assertTrue(layout.start + layout.card.width + 48.dp + layout.bar <= 860.dp)
    }

    @Test
    fun `there is a size for a window without space`() {
        val layout = StoryLayout.of(DpSize(1.dp, 1.dp), 64.dp)
        assertTrue(layout.card.width > 0.dp && layout.card.height > 0.dp)
    }

    @Test
    fun `a picture fills the card when little is lost`() {
        assertTrue(fillsCard(1080, 1920, isArt = false))
        assertTrue(fillsCard(1080, 1800, isArt = false))
        assertFalse(fillsCard(1200, 1200, isArt = false))
        assertTrue(fillsCard(1200, 1200, isArt = true))
        assertTrue(fillsCard(0, 0, isArt = false))
    }
}
