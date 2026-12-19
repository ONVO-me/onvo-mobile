package me.onvo.ui.feature.stories

import kotlin.test.Test
import kotlin.test.assertEquals

class StoryImageCodecTest {
    @Test
    fun storyTargetPixelsPreservesAspectAndCapsLongestEdge() {
        assertEquals(810 to 1440, storyTargetPixels(1080, 1920, maxEdge = 1440))
        assertEquals(720 to 1280, storyTargetPixels(720, 1280, maxEdge = 1440))
        assertEquals(1440 to 810, storyTargetPixels(2560, 1440, maxEdge = 1440))
        assertEquals(1 to 1, storyTargetPixels(0, 0, maxEdge = 1440))
    }

    @Test
    fun storyShareUrlUsesCanonicalStoryPath() {
        assertEquals("https://onvo.me/story/12345", storyShareUrl("12345"))
    }
}
