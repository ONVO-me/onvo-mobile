package me.onvo.feature.player.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.navigation.PlayerOrigins

class PlayerOriginsTest {
    private val screen = Size(390f, 844f)
    private val origins = PlayerOrigins()
    private val row = Rect(16f, 300f, 96f, 380f)
    private val header = Rect(0f, 100f, 390f, 300f)
    private val shelf = PlayerOrigins.Token()
    private val page = PlayerOrigins.Token()

    @Test
    fun `the newest visible place wins`() {
        origins.setCover("a", shelf, row)
        origins.setCover("a", page, header)
        assertEquals(header, origins.cover("a", screen))
        origins.setCover("a", shelf, row)
        assertEquals(row, origins.cover("a", screen))
        // Scrolled away, so the other place takes over.
        origins.setCover("a", shelf, row.translate(0f, -900f))
        assertEquals(header, origins.cover("a", screen))
        assertNull(origins.cover("b", screen))
    }

    @Test
    fun `a place that leaves takes only its own frame`() {
        origins.setCover("a", shelf, row)
        origins.setCover("a", page, header)
        origins.removeCover("a", page)
        assertEquals(row, origins.cover("a", screen))
        origins.removeCover("a", page)
        origins.removeCover("a", shelf)
        assertNull(origins.cover("a", screen))
    }

    @Test
    fun `a frame without a size is no origin`() {
        origins.setCover("a", shelf, Rect(10f, 10f, 12f, 12f))
        assertNull(origins.cover("a", screen))
    }

    @Test
    fun `opaque full-screen occlusion flag starts false and toggles cleanly`() {
        assertFalse(origins.isOpaqueFullScreen)
        origins.isOpaqueFullScreen = true
        assertTrue(origins.isOpaqueFullScreen)
        origins.isOpaqueFullScreen = false
        assertFalse(origins.isOpaqueFullScreen)
    }
}
