package me.onvo.platform.media

import kotlin.test.Test
import kotlin.test.assertEquals

class ImageResizerMathTest {
    @Test
    fun neverUpscalesSmallerImage() {
        assertEquals(400 to 300, computeScaledPixelDimensions(400, 300, 1280))
        assertEquals(512 to 512, computeScaledPixelDimensions(512, 512, 512))
    }

    @Test
    fun downscalesLandscapeAndPortraitProportionally() {
        // 3840x2160 down to 1280 max -> 1280x720
        assertEquals(1280 to 720, computeScaledPixelDimensions(3840, 2160, 1280))
        // 2160x3840 down to 1440 max -> 810x1440 (story preset)
        assertEquals(810 to 1440, computeScaledPixelDimensions(2160, 3840, 1440))
        // 2048x2048 down to 512 max -> 512x512 (avatar preset)
        assertEquals(512 to 512, computeScaledPixelDimensions(2048, 2048, 512))
    }

    @Test
    fun handlesInvalidAndExtremeAspectRatios() {
        assertEquals(0 to 0, computeScaledPixelDimensions(0, 100, 512))
        assertEquals(0 to 0, computeScaledPixelDimensions(100, -5, 512))
        assertEquals(0 to 0, computeScaledPixelDimensions(100, 100, 0))
        // Extreme 10000x1 clamps short side to at least 1 pixel.
        assertEquals(512 to 1, computeScaledPixelDimensions(10000, 1, 512))
    }
}
