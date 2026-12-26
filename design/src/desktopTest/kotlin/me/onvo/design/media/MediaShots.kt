package me.onvo.design.media

import androidx.compose.runtime.LaunchedEffect
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.onvo
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.samples.SAMPLE_HOST
import me.onvo.testkit.shoot

/** The full screen parts. Everything else is on the pages of the gallery. */
class MediaShots {
    private val specs = listOf(ShotSpec(), ShotSpec(isDark = false, language = "ar"), ShotSpec(width = 915, height = 412))

    private fun check(files: List<File>) = assertTrue(files.all { it.length() > 10_000 })

    @Test
    fun viewer() {
        val items =
            MediaItem.list(listOf("$SAMPLE_HOST/covers/abyss.webp", "$SAMPLE_HOST/photos/ramen.webp")).mapIndexed { index, item ->
                item.copy(caption = "The deep end, painted for the second chapter.".takeIf { index == 0 })
            }
        for (start in items.indices) {
            val files =
                shoot("viewer-$start", specs, theme = onvo) {
                    OnvoSheetHost {
                        val viewer = rememberMediaViewer()
                        LaunchedEffect(Unit) { viewer.open(items, items[start].id) }
                    }
                }
            check(files)
        }
    }
}
