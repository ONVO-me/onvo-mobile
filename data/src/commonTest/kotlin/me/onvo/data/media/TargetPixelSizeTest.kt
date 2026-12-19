package me.onvo.data.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.targetPixelSize

class TargetPixelSizeTest {
    @Test
    fun uploadPurpose_constantsMatchPixelAndQualitySpec() {
        assertEquals(512, UploadPurpose.Avatar.maxPixels)
        assertEquals(0.85f, UploadPurpose.Avatar.jpegQuality)
        assertEquals(1440, UploadPurpose.Story.maxPixels)
        assertEquals(0.85f, UploadPurpose.Story.jpegQuality)
        assertEquals(1280, UploadPurpose.Message.maxPixels)
        assertEquals(0.72f, UploadPurpose.Message.jpegQuality)
    }

    @Test
    fun landscapeImageDownscalesToMaxPixelsPreservingAspectRatio() {
        assertEquals(1280 to 960, targetPixelSize(4000, 3000, UploadPurpose.Message.maxPixels))
        assertEquals(1440 to 810, targetPixelSize(3840, 2160, UploadPurpose.Story.maxPixels))
    }

    @Test
    fun portraitImageDownscalesToMaxPixelsPreservingAspectRatio() {
        assertEquals(1080 to 1440, targetPixelSize(3000, 4000, UploadPurpose.Story.maxPixels))
        assertEquals(720 to 1280, targetPixelSize(2160, 3840, UploadPurpose.Message.maxPixels))
    }

    @Test
    fun squareImageDownscalesExact() {
        assertEquals(512 to 512, targetPixelSize(2048, 2048, UploadPurpose.Avatar.maxPixels))
    }

    @Test
    fun neverUpscalesWhenWithinMaxPixels() {
        assertEquals(320 to 240, targetPixelSize(320, 240, UploadPurpose.Avatar.maxPixels))
        assertEquals(512 to 512, targetPixelSize(512, 512, UploadPurpose.Avatar.maxPixels))
        assertEquals(1280 to 720, targetPixelSize(1280, 720, UploadPurpose.Message.maxPixels))
    }

    @Test
    fun extremeAspectRatioClampsShortEdgeToAtLeastOne() {
        assertEquals(512 to 1, targetPixelSize(10_000, 1, UploadPurpose.Avatar.maxPixels))
        assertEquals(1 to 512, targetPixelSize(1, 10_000, UploadPurpose.Avatar.maxPixels))
        assertEquals(1 to 1, targetPixelSize(500, 100, 1))
    }

    @Test
    fun nonPositiveArgumentsThrowIllegalArgumentException() {
        assertFailsWith<IllegalArgumentException> { targetPixelSize(0, 100, 512) }
        assertFailsWith<IllegalArgumentException> { targetPixelSize(100, 0, 512) }
        assertFailsWith<IllegalArgumentException> { targetPixelSize(-10, 100, 512) }
        assertFailsWith<IllegalArgumentException> { targetPixelSize(100, 100, 0) }
        assertFailsWith<IllegalArgumentException> { targetPixelSize(100, 100, -1) }
    }
}
