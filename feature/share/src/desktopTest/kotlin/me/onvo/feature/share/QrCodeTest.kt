package me.onvo.feature.share

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import me.onvo.feature.share.link.QrCode

class QrCodeTest {
    @Test
    fun `the picture shows the modules with a quiet zone and a clear middle`() {
        val code = QrCode("https://onvo.me/lina.k")
        val pixels = code.picture(ColorPainter(Color.White), 1024).toPixelMap()
        val module = 1024 / (code.size + 8)
        val start = (1024 - module * code.size) / 2
        assertTrue(module >= 4)
        for (at in 0 until 1024) assertEquals(Color.White, pixels[at, start / 2], "quiet zone")
        val middle = code.size / 2
        var checked = 0
        for (row in 0 until code.size) {
            for (column in 0 until code.size) {
                val away = maxOf(kotlin.math.abs(row - middle), kotlin.math.abs(column - middle))
                if (away < code.size * 0.13) continue
                val pixel = pixels[start + column * module + module / 2, start + row * module + module / 2]
                assertEquals(code.isDark(column, row), pixel.red < 0.5f, "module $column, $row")
                checked++
            }
        }
        assertTrue(checked > code.size * code.size * 0.9)
    }
}
