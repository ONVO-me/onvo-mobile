package me.onvo.ui.feature.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComposerMediaValidationTest {
    @Test
    fun isVideoPath_detectsVideoExtensionsCaseInsensitively() {
        assertTrue(ComposerMediaValidation.isVideoPath("file:///tmp/clip.mp4"))
        assertTrue(ComposerMediaValidation.isVideoPath("file:///tmp/CLIP.MOV"))
        assertTrue(ComposerMediaValidation.isVideoPath("content://media/external/video.webm?raw=1"))
        assertTrue(ComposerMediaValidation.isVideoPath("/Users/test/movie.m4v"))
        assertFalse(ComposerMediaValidation.isVideoPath("file:///tmp/photo.jpg"))
        assertFalse(ComposerMediaValidation.isVideoPath("file:///tmp/photo.heic"))
        assertFalse(ComposerMediaValidation.isVideoPath("content://media/picker/0/photo/123"))
    }

    @Test
    fun detectFormat_distinguishesVideoContainersFromImages() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".encodeToByteArray()
        val heic = byteArrayOf(0, 0, 0, 24) + "ftypheic".encodeToByteArray()

        val mp4 = byteArrayOf(0, 0, 0, 24) + "ftypisom".encodeToByteArray()
        val mov = byteArrayOf(0, 0, 0, 20) + "ftypqt  ".encodeToByteArray()
        val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
        val avi = "RIFF\u0000\u0000\u0000\u0000AVI ".encodeToByteArray()

        assertEquals(PickedMediaFormat.Image, ComposerMediaValidation.detectFormat(jpeg))
        assertEquals(PickedMediaFormat.Image, ComposerMediaValidation.detectFormat(png))
        assertEquals(PickedMediaFormat.Image, ComposerMediaValidation.detectFormat(webp))
        assertEquals(PickedMediaFormat.Image, ComposerMediaValidation.detectFormat(heic))

        assertEquals(PickedMediaFormat.Video, ComposerMediaValidation.detectFormat(mp4))
        assertEquals(PickedMediaFormat.Video, ComposerMediaValidation.detectFormat(mov))
        assertEquals(PickedMediaFormat.Video, ComposerMediaValidation.detectFormat(webm))
        assertEquals(PickedMediaFormat.Video, ComposerMediaValidation.detectFormat(avi))
        assertEquals(PickedMediaFormat.Unknown, ComposerMediaValidation.detectFormat(byteArrayOf(1, 2, 3)))
    }
}
