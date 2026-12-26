package me.onvo.design.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

/** Text on glass keeps a contrast of 4.5 to 1 over any content. */
class GlassToneTest {
    private val steps = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
    private val everyColor = steps.flatMap { r -> steps.flatMap { g -> steps.map { b -> Color(r, g, b) } } }

    private fun contrast(
        text: Color,
        surface: Color,
    ): Float {
        val a = text.compositeOver(surface).luminance() + 0.05f
        val b = surface.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }

    @Test
    fun `text is readable over every color`() {
        for (colors in listOf(OnvoColors.Dark, OnvoColors.Light)) {
            val cases =
                listOf(
                    GlassVariant.Regular to listOf(colors.text, colors.textSecondary),
                    GlassVariant.Clear to listOf(Color.White),
                    GlassVariant.Action to listOf(colors.onAction),
                    GlassVariant.Tinted(colors.danger) to listOf(colors.text),
                    GlassVariant.Tinted(Color.Yellow) to listOf(colors.text),
                    GlassVariant.Tinted(Color.Blue) to listOf(colors.text),
                )
            for ((variant, texts) in cases) {
                val tone = GlassTone.of(variant, colors)
                for (text in texts) {
                    val worst = everyColor.minBy { contrast(text, tone.map(it)) }
                    val value = contrast(text, tone.map(worst))
                    assertTrue(value >= 4.5f, "$variant dark=${colors.isDark} over $worst has only $value")
                }
            }
        }
    }

    @Test
    fun `the surface without blur is readable too`() {
        for (colors in listOf(OnvoColors.Dark, OnvoColors.Light)) {
            for (behind in listOf(Color.White, Color.Black)) {
                val regular = GlassTone.of(GlassVariant.Regular, colors).solid.compositeOver(behind)
                assertTrue(contrast(colors.textSecondary, regular) >= 4.5f)
                val clear = GlassTone.of(GlassVariant.Clear, colors).solid.compositeOver(behind)
                assertTrue(contrast(Color.White, clear) >= 4.5f)
            }
        }
    }

    @Test
    fun `the drawn glass keeps the limits`() {
        for (isDark in listOf(true, false)) {
            val colors = if (isDark) OnvoColors.Dark else OnvoColors.Light
            for (quality in listOf(GlassQuality.Lens, GlassQuality.Blur)) {
                for (behind in listOf(Color.White, Color.Black, Color.Yellow, Color.Blue)) {
                    val shown = middleOf(isDark, quality, behind)
                    val value = contrast(colors.textSecondary, shown)
                    assertTrue(value >= 4.4f, "$quality dark=$isDark over $behind is $shown with $value")
                    if (quality == GlassQuality.Lens) {
                        val expected = GlassTone.of(GlassVariant.Regular, colors).map(behind)
                        assertTrue(isClose(expected, shown), "$behind should become $expected but is $shown")
                    }
                }
            }
        }
    }

    private fun isClose(
        a: Color,
        b: Color,
    ) = abs(a.red - b.red) < 0.03f && abs(a.green - b.green) < 0.03f && abs(a.blue - b.blue) < 0.03f

    private fun middleOf(
        isDark: Boolean,
        quality: GlassQuality,
        behind: Color,
    ): Color {
        val scene =
            ImageComposeScene(200, 200, Density(1f)) {
                OnvoTheme(isDark) {
                    CompositionLocalProvider(LocalGlassQuality provides quality) {
                        GlassScene(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().glassSource().background(behind))
                            Box(Modifier.align(Alignment.Center).size(160.dp, 60.dp).glass())
                        }
                    }
                }
            }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            return scene.render(100_000_000L).toComposeImageBitmap().toPixelMap()[100, 100]
        } finally {
            scene.close()
        }
    }
}
