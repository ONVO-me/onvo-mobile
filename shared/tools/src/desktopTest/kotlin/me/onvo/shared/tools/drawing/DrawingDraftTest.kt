package me.onvo.shared.tools.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import me.onvo.shared.tools.DraftFiles
import me.onvo.shared.tools.DrawingDraft
import org.jetbrains.skia.Image

class DrawingDraftTest {
    private val red = Color.Red.toArgb()
    private val blue = Color.Blue.toArgb()

    private fun marker(
        y: Float,
        color: Int = red,
        tool: InkTool = InkTool.Marker,
    ) = DrawingStep.Ink(tool, color, 10f, 1f, listOf(10f, y, 0.5f, 50f, y, 0.5f, 90f, y, 0.5f))

    private fun DrawingDraft.pixels() = IntArray(width * height).also { ink().readPixels(it) }

    @AfterTest
    fun clean() = DraftFiles.deleteAll()

    @Test
    fun `undo and redo give back exactly the same pixels`() {
        val draft = DrawingDraft(100, 100)
        // More steps than between two copies, so that both ways of going back are used.
        val pictures =
            (0 until 25).map { i ->
                draft.add(marker(5f + i * 3, if (i % 2 == 0) red else blue))
                draft.pixels()
            }
        repeat(24) { draft.undo() }
        assertContentEquals(pictures[0], draft.pixels())
        repeat(14) { draft.redo() }
        assertContentEquals(pictures[14], draft.pixels())
        repeat(10) { draft.redo() }
        assertContentEquals(pictures[24], draft.pixels())
        assertFalse(draft.canRedo)
    }

    @Test
    fun `a new step after undo drops what was undone`() {
        val draft = DrawingDraft(100, 100)
        draft.add(marker(20f))
        draft.add(marker(40f))
        draft.undo()
        draft.add(marker(60f, blue))
        assertFalse(draft.canRedo)
        assertEquals(Color.White, draft.colorAt(50f, 40f))
        assertEquals(Color.Blue, draft.colorAt(50f, 60f))
    }

    @Test
    fun `clearing can be undone and an empty paper is not worth sending`() {
        val draft = DrawingDraft(100, 100)
        assertTrue(draft.isEmpty)
        draft.add(DrawingStep.Paper(blue))
        assertTrue(draft.isEmpty)
        draft.add(marker(50f))
        assertFalse(draft.isEmpty)
        draft.clear()
        assertTrue(draft.isEmpty)
        assertEquals(Color.Blue, draft.colorAt(50f, 50f))
        draft.undo()
        assertFalse(draft.isEmpty)
        assertEquals(Color.Red, draft.colorAt(50f, 50f))
    }

    @Test
    fun `the eraser takes ink and leaves the paper`() {
        val draft = DrawingDraft(100, 100)
        draft.add(DrawingStep.Paper(blue))
        draft.add(marker(50f))
        draft.add(marker(50f, tool = InkTool.Eraser).copy(width = 20f))
        assertEquals(Color.Blue, draft.colorAt(50f, 50f))
    }

    @Test
    fun `pouring fills the inside of a shape and nothing around it`() {
        val draft = DrawingDraft(100, 100)
        draft.add(DrawingStep.Shape(ShapeKind.Rectangle, red, 4f, 1f, 20f, 20f, 80f, 80f))
        draft.add(DrawingStep.Fill(blue, 1f, 50f, 50f, 0.15f))
        assertEquals(Color.Blue, draft.colorAt(50f, 50f))
        assertEquals(Color.Blue, draft.colorAt(24f, 24f))
        assertEquals(Color.Red, draft.colorAt(20f, 50f))
        assertEquals(Color.White, draft.colorAt(5f, 5f))
    }

    @Test
    fun `pouring over ink gives the ink another color`() {
        val draft = DrawingDraft(100, 100)
        draft.add(marker(50f).copy(width = 30f))
        draft.add(DrawingStep.Fill(blue, 1f, 50f, 50f, 0.15f))
        assertEquals(Color.Blue, draft.colorAt(50f, 50f))
        assertEquals(Color.White, draft.colorAt(50f, 5f))
    }

    @Test
    fun `the picture has the paper behind the ink`() = runBlocking {
        val draft = DrawingDraft(100, 80)
        draft.add(DrawingStep.Paper(blue))
        draft.add(marker(40f))
        val result = draft.export()
        val image = Image.makeFromEncoded(result.png)
        assertEquals(100 to 80, image.width to image.height)
        val bitmap =
            org.jetbrains.skia.Bitmap
                .makeFromImage(image)
        assertEquals(red, bitmap.getColor(50, 40))
        assertEquals(blue, bitmap.getColor(50, 5))
    }

    @Test
    fun `a drawing survives the end of the app`() {
        val steps =
            listOf(
                marker(12.3456f),
                DrawingStep.Shape(ShapeKind.Arrow, blue, 4f, 0.5f, 1f, 2f, 3f, 4f),
                DrawingStep.Fill(red, 1f, 5f, 6f, 0.2f),
                DrawingStep.Paper(blue),
                DrawingStep.Clear,
            )
        DrawingFile("post", 100, 100).write(steps)
        val read = DrawingFile("post", 100, 100).read()
        assertEquals(steps.drop(1), read.drop(1))
        assertTrue(abs((read.first() as DrawingStep.Ink).points[1] - 12.3456f) < 0.01f)
        assertEquals(emptyList(), DrawingFile("story", 100, 100).read())
        assertEquals(emptyList(), DrawingFile("post", 100, 200).read())
    }

    @Test
    fun `a broken file is an empty paper`() {
        DrawingFile("post", 100, 100).write(listOf(marker(1f)))
        DraftFiles.write("drawing-post-100x100.json", "{\"steps\":[{\"type\":\"spray\"}]}")
        assertEquals(emptyList(), DrawingFile("post", 100, 100).read())
        DrawingFile("post", 100, 100).write(emptyList())
        assertNull(DraftFiles.read("drawing-post-100x100.json"))
    }

    @Test
    fun `the end of a line is where the finger left`() {
        val recorder = InkRecorder(width = 10f, smoothing = 1f, hasPressure = false)
        recorder.add(0f, 0f, 1f)
        repeat(10) { recorder.add(it * 10f, 0f, 1f) }
        assertTrue(recorder.points()[recorder.points().size - 3] < 90f)
        recorder.finish(90f, 0f)
        assertEquals(90f, recorder.points()[recorder.points().size - 3])
        recorder.add(Float.NaN, 0f, 1f)
        assertTrue(recorder.points().all { it.isFinite() })
    }

    @Test
    fun `pouring outside of the paper does nothing`() {
        assertNull(FloodFill.mask(IntArray(4), 2, 2, 2, 0, 0f))
        val around = assertNotNull(FloodFill.mask(intArrayOf(red, blue, blue, blue), 2, 2, 0, 0, 0f))
        assertEquals(listOf(true, true, true, false), around.toList())
    }

    @Test
    fun `zooming keeps what is under the fingers`() {
        val view = BoardView(1000, 1000)
        view.resize(Size(500f, 800f))
        assertEquals(0.5f, view.scale)
        val fingers = Offset(200f, 400f)
        val before = view.toDrawing(fingers)
        view.transform(fingers, Offset.Zero, 3f)
        val after = view.toDrawing(fingers)
        assertTrue((before - after).getDistance() < 0.01f)
        view.transform(fingers, Offset.Zero, 0.01f)
        assertFalse(view.isMoved)
    }
}
