package me.onvo.design.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EXACT = 0.01f

class CropGeometryTest {
    private val room = Rect(16f, 120f, 374f, 710f)
    private val pictures = listOf(Size(3000f, 1000f), Size(1000f, 3000f), Size(800f, 800f))

    @Test
    fun `the frame fits between the bars`() {
        for (aspect in listOf(1f, 4f / 5, 9f / 16, 16f / 9)) {
            val frame = CropGeometry.frame(room, aspect)
            assertEquals(aspect, frame.width / frame.height, EXACT)
            assertTrue(frame.left >= room.left - EXACT && frame.right <= room.right + EXACT)
            assertTrue(frame.top >= room.top - EXACT && frame.bottom <= room.bottom + EXACT)
            assertEquals(room.center.x, frame.center.x, EXACT)
        }
    }

    @Test
    fun `the kept part is what the frame shows`() {
        val frame = CropGeometry.frame(room, 1f)
        val picture = Size(3000f, 2000f)
        val part = CropGeometry.keptPart(CropGeometry.centered(frame, picture), frame, picture)
        assertEquals(500f / 3000, part.left, 0.001f)
        assertEquals(0f, part.top, 0.001f)
        assertEquals(2000f / 3000, part.width, 0.001f)
        assertEquals(1f, part.height, 0.001f)
    }

    @Test
    fun `no movement leaves an empty edge in the frame`() {
        val frame = CropGeometry.frame(room, 4f / 5)
        for (picture in pictures) {
            var place = CropGeometry.centered(frame, picture)
            val moves = listOf(Offset(900f, 0f) to 1f, Offset(0f, -2000f) to 3f, Offset(-5000f, 5000f) to 0.1f, Offset(7f, 9f) to 50f)
            for ((pan, zoom) in moves) {
                place = CropGeometry.moved(place, frame, picture, frame.center + Offset(40f, -60f), pan, zoom)
                assertTrue(place.origin.x <= frame.left + EXACT)
                assertTrue(place.origin.y <= frame.top + EXACT)
                assertTrue(place.origin.x + picture.width * place.zoom >= frame.right - EXACT)
                assertTrue(place.origin.y + picture.height * place.zoom >= frame.bottom - EXACT)
                assertTrue(place.zoom <= CropGeometry.coveringZoom(frame, picture) * CropGeometry.MOST_ZOOM + EXACT)
            }
        }
    }

    @Test
    fun `the point between the fingers stays`() {
        val frame = CropGeometry.frame(room, 1f)
        val picture = Size(1000f, 1000f)
        val place = CropGeometry.centered(frame, picture)
        val finger = frame.center + Offset(30f, 20f)
        val before = (finger - place.origin) / place.zoom
        val zoomed = CropGeometry.moved(place, frame, picture, finger, Offset.Zero, 2f)
        val after = (finger - zoomed.origin) / zoomed.zoom
        assertEquals(before.x, after.x, 0.1f)
        assertEquals(before.y, after.y, 0.1f)
    }

    @Test
    fun `a free frame stays inside the picture and keeps its smallest size`() {
        val start = Rect(100f, 200f, 300f, 400f)
        val limits = Rect(50f, 150f, 350f, 450f)
        val corner = Offset(-1f, -1f)
        assertEquals(Rect(50f, 150f, 300f, 400f), CropGeometry.resized(start, corner, Offset(-900f, -900f), limits, 72f))
        assertEquals(Rect(228f, 328f, 300f, 400f), CropGeometry.resized(start, corner, Offset(900f, 900f), limits, 72f))
        assertEquals(Rect(100f, 200f, 350f, 400f), CropGeometry.resized(start, Offset(1f, 0f), Offset(900f, 900f), limits, 72f))
    }

    @Test
    fun `fingers take the nearest edge and leave the middle alone`() {
        val frame = Rect(100f, 200f, 300f, 400f)
        assertEquals(Offset(-1f, -1f), CropGeometry.handle(frame, Offset(90f, 210f), 28f))
        assertEquals(Offset(1f, 0f), CropGeometry.handle(frame, Offset(310f, 300f), 28f))
        assertNull(CropGeometry.handle(frame, Offset(200f, 300f), 28f))
        assertNull(CropGeometry.handle(frame, Offset(20f, 300f), 28f))
        // In a tiny frame an edge is near everywhere. The nearer one wins.
        assertEquals(Offset(1f, 0f), CropGeometry.handle(Rect(0f, 0f, 40f, 200f), Offset(35f, 100f), 28f))
    }

    @Test
    fun `turning swaps the sides and starts in the middle again`() {
        val state = CropState(Size(3000f, 2000f), CropShape.Free)
        state.layOut(room)
        assertEquals(1.5f, state.frame.width / state.frame.height, EXACT)
        state.turn()
        assertEquals(2f / 3, state.frame.width / state.frame.height, EXACT)
        val crop = state.crop()
        assertEquals(1, crop.quarterTurns)
        assertEquals(1f, crop.width, 0.001f)
        assertEquals(1f, crop.height, 0.001f)
        repeat(3) { state.turn() }
        assertEquals(0, state.crop().quarterTurns)
    }
}

class ViewerGeometryTest {
    private val screen = Size(1080f, 2400f)
    private val thumbnail = Rect(40f, 600f, 340f, 900f)

    @Test
    fun `a picture starts exactly on its thumbnail`() {
        val way = ThumbnailTransform.at(0f, screen, 1.5f, thumbnail, 24f)
        val middle = Offset(screen.width / 2, screen.height / 2)
        assertEquals(thumbnail.width, way.visible.width * way.scale, 0.1f)
        assertEquals(thumbnail.height, way.visible.height * way.scale, 0.1f)
        assertEquals(thumbnail.center.x, middle.x + way.offset.x, 0.1f)
        assertEquals(thumbnail.center.y, middle.y + way.offset.y, 0.1f)
        assertEquals(24f, way.radius * way.scale, 0.1f)
    }

    @Test
    fun `an open picture is not changed`() {
        val way = ThumbnailTransform.at(1f, screen, 1.5f, thumbnail, 24f)
        assertEquals(1f, way.scale, 0.0001f)
        assertEquals(Offset.Zero, way.offset)
        assertEquals(0f, way.radius)
    }

    @Test
    fun `zooming keeps the point under the fingers`() {
        val at = Offset(300f, 900f)
        val zoom = Zoom().changed(3f, at, Offset.Zero, screen, 1f..4f)
        val middle = Offset(screen.width / 2, screen.height / 2)
        val under = (at - middle - zoom.offset) / zoom.scale
        assertEquals(at.x - middle.x, under.x, 0.1f)
        assertEquals(at.y - middle.y, under.y, 0.1f)
    }

    @Test
    fun `a zoomed picture has no empty edge and gives the page to the pager at its end`() {
        val picture = fittedRect(screen, 1.5f).size
        val zoom = Zoom(3f, Offset(9_000f, 9_000f)).settled(screen, picture)
        assertEquals((picture.width * 3 - screen.width) / 2, zoom.offset.x, 0.1f)
        assertEquals(0f, zoom.offset.y, 0.1f)
        assertFalse(zoom.canPan(Offset(20f, 0f), screen, picture))
        assertTrue(zoom.canPan(Offset(-20f, 0f), screen, picture))
        assertFalse(Zoom().canPan(Offset(-20f, 0f), screen, picture))
    }

    @Test
    fun `times are read like on every player`() {
        assertEquals("0:07", mediaTime(7_900))
        assertEquals("12:30", mediaTime(750_000))
        assertEquals("1:02:03", mediaTime(3_723_000))
        assertEquals("0:00", mediaTime(-5))
    }

    @Test
    fun `one video plays at a time`() {
        val stage = VideoStage()
        stage.enter("a")
        stage.enter("b")
        assertEquals("a", stage.current)
        stage.leave("a")
        assertEquals("b", stage.current)
        stage.hold()
        assertNull(stage.current)
        stage.release()
        stage.release()
        assertEquals("b", stage.current)
    }
}
