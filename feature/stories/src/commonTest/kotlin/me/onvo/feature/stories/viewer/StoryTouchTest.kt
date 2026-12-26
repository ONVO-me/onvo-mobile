package me.onvo.feature.stories.viewer

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoryTouchTest {
    @Test
    fun `the side where a line begins leads back`() {
        assertFalse(StoryTouch.leadsForward(0.2f, isRtl = false))
        assertTrue(StoryTouch.leadsForward(0.5f, isRtl = false))
        assertTrue(StoryTouch.leadsForward(0.2f, isRtl = true))
        assertFalse(StoryTouch.leadsForward(0.8f, isRtl = true))
    }

    @Test
    fun `a swipe against the line goes on`() {
        assertEquals(1, StoryTouch.person(-200f, 0f, 400f, isRtl = false))
        assertEquals(-1, StoryTouch.person(200f, 0f, 400f, isRtl = false))
        assertEquals(1, StoryTouch.person(200f, 0f, 400f, isRtl = true))
        assertEquals(1, StoryTouch.person(-40f, -900f, 400f, isRtl = false), "a fling is enough")
        assertEquals(0, StoryTouch.person(-60f, 0f, 400f, isRtl = false))
        assertEquals(0, StoryTouch.person(-200f, 900f, 400f, isRtl = false), "the finger went back")
    }

    @Test
    fun `pulling closes and pushing opens`() {
        assertEquals(StoryTouch.Pull.Close, StoryTouch.pull(140f, 0f))
        assertEquals(StoryTouch.Pull.Close, StoryTouch.pull(40f, 1_500f))
        assertEquals(StoryTouch.Pull.None, StoryTouch.pull(140f, -800f))
        assertEquals(StoryTouch.Pull.None, StoryTouch.pull(30f, 0f))
        assertEquals(StoryTouch.Pull.Open, StoryTouch.pull(-90f, 0f))
    }

    @Test
    fun `the end of the row gives way less and less`() {
        val near = StoryTouch.resisted(50f, 400f)
        val far = StoryTouch.resisted(400f, 400f)
        assertTrue(near in 1f..50f)
        assertTrue(far < 128f)
        assertEquals(-near, StoryTouch.resisted(-50f, 400f))
    }

    @Test
    fun `the card fits every screen`() {
        val phone = StoryLayout.of(DpSize(412.dp, 860.dp), 64.dp)
        assertEquals(412.dp, phone.card.width)
        assertTrue(phone.card.height <= 796.dp)
        assertFalse(phone.hasArrows)
        val short = StoryLayout.of(DpSize(360.dp, 600.dp), 64.dp)
        assertEquals(DpSize(360.dp, 536.dp), short.card)
        val tablet = StoryLayout.of(DpSize(1280.dp, 800.dp), 64.dp)
        assertEquals(736.dp, tablet.card.height)
        assertEquals(414.dp, tablet.card.width)
        assertTrue(tablet.hasArrows)
        val landscape = StoryLayout.of(DpSize(880.dp, 380.dp), 64.dp)
        assertTrue(landscape.card.height == 380.dp && landscape.isBeside && landscape.hasArrows)
    }
}
