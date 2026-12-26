package me.onvo.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.components.CountryPicker
import me.onvo.design.gallery.ChoicesPage
import me.onvo.design.gallery.FieldsPage
import me.onvo.design.gallery.RowsPage
import me.onvo.design.gallery.SkeletonsPage
import me.onvo.design.gallery.StatesPage
import me.onvo.design.gallery.StatusPage
import me.onvo.design.gallery.WordsPage
import me.onvo.design.theme.OnvoTheme
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.shoot

/** One picture of every page of parts, in dark, light, Arabic and with the largest text. */
class PartsShots {
    @Test
    fun choices() = page("choices", 920) { ChoicesPage() }

    @Test
    fun fields() = page("fields", 1460) { FieldsPage() }

    @Test
    fun rows() = page("rows", 1560) { RowsPage() }

    @Test
    fun status() = page("status", 1100) { StatusPage() }

    @Test
    fun states() = page("states", 1440) { StatesPage() }

    @Test
    fun skeletons() = page("skeletons", 1020) { SkeletonsPage() }

    @Test
    fun words() = page("words", 560) { WordsPage() }

    @Test
    fun countries() = page("countries", 700) { CountryPicker("SA", {}) }

    private fun page(
        name: String,
        height: Int,
        content: @Composable () -> Unit,
    ) {
        val specs =
            listOf(
                ShotSpec(height = height),
                ShotSpec(height = height, isDark = false),
                ShotSpec(height = height, language = "ar"),
            )
        draw(name, specs, content)
        draw("$name-large", listOf(ShotSpec(width = 360, height = height * 2, fontScale = 2f, density = 1.5f)), content)
    }

    private fun draw(
        name: String,
        specs: List<ShotSpec>,
        content: @Composable () -> Unit,
    ) {
        val files =
            shoot("parts-$name", specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
                Column(
                    Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(16.dp),
                    Arrangement.spacedBy(28.dp),
                ) { content() }
            }
        assertTrue(files.all { it.length() > 10_000 }, name)
    }
}
