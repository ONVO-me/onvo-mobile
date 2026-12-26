package me.onvo.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.gallery.GalleryScreen
import me.onvo.design.gallery.galleryPages
import me.onvo.design.media.MediaUrl
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.SAMPLE_HOST
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot

internal val onvo: @Composable (ShotSpec, @Composable () -> Unit) -> Unit = { spec, content ->
    OnvoTheme(spec.isDark, spec.language) { content() }
}

class GalleryShots {
    @Test
    fun `every page of the gallery draws`() {
        MediaUrl.webOrigin = SAMPLE_HOST
        for (page in galleryPages) {
            val files = shoot("gallery-${page.title.lowercase()}", theme = onvo) { GalleryScreen(start = page.title) }
            assertTrue(files.all { it.length() > 5_000 }, page.title)
        }
    }

    @Test
    fun `the gallery survives small screens with large text and wide ones`() {
        for (page in listOf("Type", "Brand", "Motion")) {
            shoot("gallery-${page.lowercase()}", extremeShots, theme = onvo) { GalleryScreen(start = page) }
        }
    }

    @Test
    fun `sample people and games have pictures without a network`() {
        val files =
            shoot("samples", theme = onvo) {
                val language = LocalLanguage.current
                Column(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    for (game in Samples.games.take(4)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                game.coverUrl,
                                null,
                                Modifier.size(128.dp, 72.dp).clip(OnvoShape.lg),
                                contentScale = ContentScale.Crop,
                            )
                            AsyncImage(game.iconUrl, null, Modifier.size(48.dp).clip(OnvoShape.md))
                            Column {
                                Text(game.title(language), style = OnvoTheme.type.headline)
                                Text(game.tagline(language), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
                            }
                        }
                    }
                    for (person in Samples.people.take(4)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(person.avatarUrl, null, Modifier.size(44.dp).clip(OnvoShape.pill))
                            Text(person.name(language), style = OnvoTheme.type.label)
                        }
                    }
                    Text(Samples.posts[3].of(language), style = OnvoTheme.type.body)
                    Text(Samples.posts[5].of(language), style = OnvoTheme.type.body)
                    AsyncImage("https://example.test/unknown.png", null, Modifier.size(72.dp).clip(OnvoShape.lg))
                }
            }
        assertTrue(files.all { it.length() > 100_000 }, files.joinToString { "${it.name} ${it.length()}" })
    }
}
