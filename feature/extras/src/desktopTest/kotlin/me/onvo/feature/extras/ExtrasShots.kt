package me.onvo.feature.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.SheetStyle
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.track
import me.onvo.feature.extras.browser.BrowserScreen
import me.onvo.feature.extras.browser.WebPageState
import me.onvo.feature.extras.browser.WebProblem
import me.onvo.feature.extras.music.MiniPlayer
import me.onvo.feature.extras.music.MusicScreen
import me.onvo.feature.extras.music.MusicScreenState
import me.onvo.feature.extras.music.NowPlaying
import me.onvo.feature.extras.music.NowPlayingState
import me.onvo.feature.extras.music.NowPlayingTab
import me.onvo.shared.tools.catalog.CatalogSearch
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.standardShots

class ExtrasShots {
    private val songs =
        listOf(
            song("1", "Paper Lanterns", "Mira Vale"),
            song("2", "A Very Long Song Title That Goes On For More Than One Line Of The Row", "The Night Swimmers, Ada Moreau"),
            song("3", "سماء بعيدة", "ليان"),
            song("4", "Static", "Kobalt", hasPreview = false),
            song("5", "Undertow", "Mira Vale"),
        )
    private val tracks = songs.mapNotNull { it.track }.toImmutableList()
    private val music = MusicState(tracks, 0, isPlaying = true, durationMs = 30_000)
    private val small = ShotSpec(width = 320, height = 640, fontScale = 2f, isDark = false, language = "ar")

    private fun shoot(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) {
        val files =
            me.onvo.testkit.shoot(
                name,
                specs,
                theme = { spec, screen -> OnvoTheme(spec.isDark, spec.language) { OnvoSheetHost { screen() } } },
                content = content,
            )
        assertTrue(files.all { it.length() > 5_000 }, "$name shows nothing")
    }

    @Test
    fun `music search`() {
        val found = CatalogSearch(CatalogKind.Song, "night", LoadState.Loaded(songs.toImmutableList()))
        shoot("music-results", standardShots) { MusicScreen(MusicScreenState(found, music), {}, {}) }
        shoot("music-start", listOf(ShotSpec())) { MusicScreen(MusicScreenState(), {}, {}) }
        shoot("music-queue", listOf(small)) { MusicScreen(MusicScreenState(music = music), {}, {}) }
        shoot("music-failed", listOf(ShotSpec(isDark = false))) {
            MusicScreen(MusicScreenState(found.copy(results = LoadState.Failed(AppError.Network.NoConnection()))), {}, {})
        }
    }

    @Test
    fun `the full player`() {
        val position = mutableStateOf(11_000L)
        shoot("player", standardShots) {
            OnvoSheet({}, SheetStyle.Tall) { NowPlaying(NowPlayingState(music), position, {}, {}) }
        }
        shoot("player-wide", listOf(ShotSpec(width = 915, height = 412))) {
            NowPlaying(NowPlayingState(music, NowPlayingTab.Related, LoadState.Loaded(tracks)), position, {}, {})
        }
        shoot("player-lyrics", listOf(ShotSpec(height = 1300))) {
            NowPlaying(NowPlayingState(music.copy(hasFailed = true, isPlaying = false), NowPlayingTab.Lyrics), position, {}, {})
        }
        shoot("player-small", listOf(small)) { NowPlaying(NowPlayingState(music), position, {}, {}) }
    }

    @Test
    fun `the capsule`() {
        val position = mutableStateOf(11_000L)
        shoot(
            "mini-player",
            listOf(ShotSpec(height = 360), ShotSpec(height = 360, isDark = false), ShotSpec(height = 360, language = "ar")),
        ) {
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MiniPlayer(music, position, {}, {})
                MiniPlayer(music.copy(isPlaying = false, index = 1), position, {}, {})
                MiniPlayer(music.copy(isBuffering = true, queue = persistentListOf(tracks[2])), position, {}, {})
                MiniPlayer(music.copy(hasFailed = true), position, {}, {})
            }
        }
    }

    @Test
    fun `the browser`() {
        val open =
            WebPageState("https://www.example.com/articles/how-to-draw").apply {
                title = "How to draw a cat in ten steps, and why nobody can"
                progress = 0.6f
                canGoBack = true
            }
        shoot("browser", standardShots) {
            BrowserScreen(open, {}, {}, {}, {}) { Box(it.background(Color.White)) }
        }
        for (problem in WebProblem.entries) {
            val state =
                WebPageState("https://accounts.very-long-name-of-a-host.example.com/a").apply {
                    this.problem = problem
                    isLoading = false
                }
            shoot("browser-" + problem.name.lowercase(), listOf(if (problem == WebProblem.Unsafe) small else ShotSpec())) {
                BrowserScreen(state, {}, {}, {}, {}) { Box(it) }
            }
        }
    }
}
