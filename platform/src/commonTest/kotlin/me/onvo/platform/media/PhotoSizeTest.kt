package me.onvo.platform.media

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoSizeTest {
    @Test
    fun `photos are scaled down and never up`() {
        assertEquals(1600 to 1200, fittedSize(8000, 6000, 1600))
        assertEquals(1200 to 1600, fittedSize(6000, 8000, 1600))
        assertEquals(640 to 480, fittedSize(640, 480, 1600))
        assertEquals(1600 to 1, fittedSize(20_000, 1, 1600))
    }

    @Test
    fun `reading in steps leaves enough pixels`() {
        assertEquals(1, sampleSize(1600, 1600))
        assertEquals(1, sampleSize(3199, 1600))
        assertEquals(2, sampleSize(3200, 1600))
        assertEquals(4, sampleSize(8000, 1600))
    }

    @Test
    fun `a crop never leaves the picture`() {
        assertContentEquals(intArrayOf(0, 0, 400, 300), PhotoCrop.Whole.pixels(400, 300))
        assertContentEquals(intArrayOf(100, 75, 200, 150), PhotoCrop(0.25f, 0.25f, 0.5f, 0.5f).pixels(400, 300))
        for (crop in listOf(PhotoCrop(-1f, -1f, 9f, 9f), PhotoCrop(1f, 1f, 0f, 0f), PhotoCrop(0.9f, 0.9f, 0.9f, 0.9f))) {
            val (x, y, width, height) = crop.pixels(400, 300)
            assertTrue(x >= 0 && y >= 0 && width >= 1 && height >= 1 && x + width <= 400 && y + height <= 300, "$crop")
        }
    }

    @Test
    fun `quality goes down until the file fits`() {
        val spec = PhotoSpec(maxPixels = 100, maxBytes = 60, quality = 85)
        val tried = mutableListOf<Int>()
        assertEquals(
            55,
            smallEnough(spec) {
                tried += it
                ByteArray(it)
            }?.size,
        )
        assertEquals(listOf(85, 70, 55), tried)
        assertNull(smallEnough(spec) { ByteArray(1000) })
        assertNull(smallEnough(spec) { null })
    }

    @Test
    fun `file names cannot leave their folder`() {
        for (name in listOf("../../databases/onvo", "a/b\\c", "..", "", "\u0000x", "x".repeat(500))) {
            val safe = safeFileName(name, "image/png")
            assertTrue('/' !in safe && '\\' !in safe && !safe.startsWith(".") && safe.length < 120, safe)
        }
    }
}
