package me.onvo.shared.tools.drawing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import me.onvo.platform.system.GallerySaver
import me.onvo.shared.tools.DrawingBoard
import me.onvo.shared.tools.DrawingDraft
import me.onvo.shared.tools.shoot
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.standardShots

class DrawingShots {
    private val noGallery =
        object : GallerySaver {
            override suspend fun savePng(
                bytes: ByteArray,
                fileName: String,
            ): String? = null
        }

    /** A landscape in the evening, with every tool in it. */
    private fun sample() = DrawingDraft().apply {
        fun ink(
            tool: InkTool,
            color: Long,
            width: Float,
            count: Int,
            place: (Float) -> Triple<Float, Float, Float>,
        ) {
            val points = (0..count).flatMap { place(it / count.toFloat()).toList() }
            add(DrawingStep.Ink(tool, Color(color).toArgb(), width, 1f, points))
        }
        add(DrawingStep.Paper(Color(0xFFFFF6E0).toArgb()))
        ink(InkTool.Marker, 0xFF1FA45B, 26f, 60) { Triple(-20f + 1120f * it, 880f + 60f * sin(it * 7f), 0.5f) }
        add(DrawingStep.Fill(Color(0xFF1FA45B).toArgb(), 1f, 500f, 1200f, 0.2f))
        add(DrawingStep.Shape(ShapeKind.Ellipse, Color(0xFFFF7A1A).toArgb(), 18f, 1f, 640f, 180f, 880f, 420f))
        add(DrawingStep.Fill(Color(0xFFFFC83D).toArgb(), 1f, 760f, 300f, 0.2f))
        for (i in 0 until 10) {
            val angle = i * 2 * PI.toFloat() / 10
            ink(InkTool.Pen, 0xFFFF7A1A, 26f, 8) {
                Triple(760f + cos(angle) * (150f + 90f * it), 300f + sin(angle) * (150f + 90f * it), 1f - it)
            }
        }
        ink(InkTool.Pen, 0xFF111111, 34f, 160) {
            Triple(140f + 460f * it, 560f - 120f * sin(it * 19f), 0.25f + 0.75f * sin(it * 19f).let { s -> s * s })
        }
        ink(InkTool.Highlighter, 0xFFFF5CA8, 70f, 20) { Triple(140f + 460f * it, 720f, 0.5f) }
        add(DrawingStep.Shape(ShapeKind.Arrow, Color(0xFF2F6BFF).toArgb(), 14f, 1f, 260f, 1160f, 560f, 1010f))
        add(DrawingStep.Shape(ShapeKind.Rectangle, Color.White.toArgb(), 14f, 1f, 640f, 1000f, 900f, 1200f))
        ink(InkTool.Eraser, 0xFF000000, 40f, 30) { Triple(60f + 960f * it, 1280f, 0.5f) }
    }

    @Test
    fun `the board on phones and tablets`() {
        val sizes = standardShots + ShotSpec(width = 320, height = 640, fontScale = 2f, language = "ar", isDark = false)
        shoot("drawing-board", sizes) { DrawingBoard({}, {}, draft = sample(), gallery = noGallery) }
        shoot("drawing-board-wide", listOf(ShotSpec(width = 915, height = 412))) {
            DrawingBoard({}, {}, draft = sample(), gallery = noGallery)
        }
    }

    @Test
    fun `the color sheet`() {
        shoot("drawing-color", listOf(ShotSpec(), ShotSpec(isDark = false, language = "ar"))) {
            ColorSheet("Color", Color(0xFF2F6BFF), {}, {}, onPick = {})
        }
        shoot("drawing-brush", listOf(ShotSpec())) { BrushSheet(BoardTools()) {} }
    }
}
