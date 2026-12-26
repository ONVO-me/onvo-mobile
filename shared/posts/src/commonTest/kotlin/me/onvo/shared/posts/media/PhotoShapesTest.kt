package me.onvo.shared.posts.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoShapesTest {
    @Test
    fun `a picture keeps its shape as far as a feed allows it`() {
        assertNull(PhotoShapes.of("shape-a"))
        assertEquals(1.5f, PhotoShapes.learn("shape-a", 300, 200))
        assertEquals(1.5f, PhotoShapes.of("shape-a"))
        assertEquals(0.8f, PhotoShapes.learn("shape-b", 100, 900))
        assertEquals(2f, PhotoShapes.learn("shape-c", 900, 100))
        assertNull(PhotoShapes.learn("shape-d", 0, 100))
    }
}
