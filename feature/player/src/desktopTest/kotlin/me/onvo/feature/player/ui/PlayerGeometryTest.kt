package me.onvo.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.feature.player.ui.PlayerGeometry.Insets
import me.onvo.feature.player.ui.PlayerGeometry.Layout

class PlayerGeometryTest {
    private val phone = Size(393f, 852f)
    private val notch = Insets(top = 59f, bottom = 34f)

    private fun geometry(
        width: Float,
        height: Float,
        insets: Insets = Insets(),
    ) = PlayerGeometry(Size(width, height), insets)

    @Test
    fun `immersive games learn what covers them`() {
        val view = PlayerGeometry(phone, notch).viewport(isCollapsed = false)
        assertEquals(393f, view.width)
        assertEquals(852f, view.height)
        assertEquals(Insets(top = 113f, bottom = 34f), view.insets)
        assertTrue(view.toContract().fullscreen)
    }

    @Test
    fun `landscape insets`() {
        val view = geometry(852f, 393f, Insets(left = 59f, bottom = 21f, right = 59f)).viewport(isCollapsed = false)
        assertEquals(Insets(top = 64f, right = 59f, bottom = 21f, left = 59f), view.insets)
    }

    @Test
    fun `tucking the controls away does not move the game`() {
        val geometry = PlayerGeometry(phone, notch)
        assertEquals(geometry.viewport(false).insets, geometry.viewport(true).insets)
        assertTrue(geometry.viewport(true).isCollapsed)
    }

    @Test
    fun `standard games start below the bar`() {
        val geometry = PlayerGeometry(phone, notch, Layout.Standard)
        assertEquals(Rect(0f, 115f, 393f, 852f), geometry.game)
        assertEquals(Insets(bottom = 34f), geometry.viewport(false).insets)
    }

    @Test
    fun `portrait games are centered on a wide screen`() {
        val frame = PlayerGeometry(Size(1194f, 834f), Insets(top = 24f, bottom = 20f), Layout.Portrait).game
        assertEquals(834 * 0.64f, frame.width, 0.001f)
        assertEquals(597f, frame.center.x, 0.001f)
    }

    @Test
    fun `gutters follow the browser player`() {
        assertEquals(6f, geometry(320f, 568f).gutter)
        assertEquals(10f, PlayerGeometry(phone, notch).gutter)
        assertEquals(16f, geometry(1024f, 768f).gutter)
    }

    @Test
    fun `only wide or short screens put the sheet beside the game`() {
        assertTrue(geometry(852f, 393f).usesSidePanel)
        assertTrue(geometry(820f, 1180f).usesSidePanel)
        assertFalse(PlayerGeometry(phone, notch).usesSidePanel)
    }

    @Test
    fun `the small button flies to the nearest corner`() {
        val geometry = PlayerGeometry(phone, notch)
        for (corner in PlayerCorner.entries) assertEquals(corner, geometry.corner(geometry.center(corner)))
        assertEquals(Offset(359f, 794f), geometry.center(PlayerCorner.BottomRight))
    }

    @Test
    fun `messages float between the bar and the thumbs`() {
        for (size in listOf(phone, Size(852f, 393f), Size(1194f, 834f), Size(320f, 480f))) {
            val geometry = PlayerGeometry(size, notch)
            val place = geometry.floatingChat
            assertTrue(place.top >= 0 && place.top <= place.bottom, "$size")
            assertTrue(place.bottom < size.height - notch.bottom - 100 || geometry.isShort, "$size")
            assertTrue(geometry.floatingWidth <= place.width, "$size")
        }
    }

    @Test
    fun `the morph starts on the screen and ends on the cover`() {
        val cover = Rect(20f, 700f, 80f, 760f)
        val start = PlayerMorph(0f, phone, cover)
        assertEquals(Rect(Offset.Zero, phone), start.frame)
        assertEquals(1f, start.scale)
        assertEquals(0f, start.radius)
        val end = start.copy(progress = 1f)
        assertEquals(cover, end.frame)
        assertEquals(14f, end.radius)
        assertEquals(60 / 393f, end.scale, 0.0001f, "the picture has to fill the cover")
    }

    @Test
    fun `a drag never closes by itself and upward does nothing`() {
        assertEquals(0f, DismissDrag.progress(-80f, 852f))
        assertTrue(DismissDrag.progress(2000f, 852f) < 0.5f)
        assertFalse(DismissDrag.minimizes(60f, 90f))
        assertTrue(DismissDrag.minimizes(60f, 500f), "a flick is enough")
        assertTrue(DismissDrag.minimizes(200f, 210f))
        assertFalse(DismissDrag.minimizes(4f, 500f))
    }
}
