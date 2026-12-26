package me.onvo.shared.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.state.LoadState
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.Gif
import me.onvo.platform.media.SoundPlayer
import me.onvo.platform.media.SoundState
import me.onvo.shared.tools.catalog.CatalogSearch
import me.onvo.shared.tools.voice.RecordingBar
import me.onvo.shared.tools.voice.Waveform
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.standardShots

private class FakeSound(
    now: SoundState,
    at: Long,
) : SoundPlayer {
    override val state = MutableStateFlow(now)
    override val position = MutableStateFlow(at)

    override fun toggle(
        id: String,
        source: String,
    ) = Unit

    override fun pause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun stop() = Unit
}

class PickerShots {
    private val sound = FakeSound(SoundState("1", isPlaying = true, durationMs = 30_000), 11_000)
    private val songs =
        persistentListOf(
            CatalogItem("1", "Paper Lanterns", CatalogKind.Song, artist = "Mira Vale", previewUrl = "https://p.example/1"),
            CatalogItem("2", "A Very Long Song Title That Goes On For More Than One Line", CatalogKind.Song, artist = "The Night Swimmers"),
            CatalogItem("3", "سماء بعيدة", CatalogKind.Song, artist = "ليان", previewUrl = "https://p.example/3"),
        )
    private val films =
        persistentListOf(
            CatalogItem("1", "The Quiet Sea", CatalogKind.Movie, year = 2019),
            CatalogItem("2", "Seven Doors, or How to Leave a House", CatalogKind.Movie, year = 2024),
        )

    @Composable
    private fun Picker(
        search: CatalogSearch,
        kinds: List<CatalogKind>,
        title: String,
    ) = OnvoSheet({}, SheetStyle.Tall) {
        CatalogSheetContent(search, kinds.toImmutableList(), title, {}, {}, {}, {}, {}) { sound }
    }

    @Test
    fun `songs and films`() {
        val song = CatalogSearch(CatalogKind.Song, "night", LoadState.Loaded(songs))
        shoot("picker-songs") { Picker(song, listOf(CatalogKind.Song), "Song") }
        val film = CatalogSearch(CatalogKind.Movie, "sea", LoadState.Loaded(films))
        shoot("picker-films", listOf(ShotSpec(isDark = false), ShotSpec(width = 320, height = 640, fontScale = 2f, language = "ar"))) {
            Picker(film, CatalogKind.entries, "Movies and songs")
        }
        val states: Map<String, LoadState<ImmutableList<CatalogItem>>> =
            mapOf(
                "start" to LoadState.Idle,
                "loading" to LoadState.Loading,
                "none" to LoadState.Loaded(persistentListOf<CatalogItem>()),
                "failed" to LoadState.Failed(AppError.Network.ServerError(503)),
            )
        for ((name, results) in states) {
            shoot("picker-$name", listOf(ShotSpec())) {
                Picker(film.copy(results = results), listOf(CatalogKind.Movie, CatalogKind.Tv), "Movies and TV shows")
            }
        }
    }

    @Test
    fun `gifs`() {
        val gifs = List(9) { Gif("$it", "Cat $it", "", "", 200, listOf(120, 200, 150, 260)[it % 4]) }.toImmutableList()
        shoot("picker-gifs", standardShots.take(2)) {
            OnvoSheet({}, SheetStyle.Tall) { GifSheetContent(PagedState(gifs, PagedPhase.Loaded, hasMore = true), "", {}, {}, {}, {}, {}) }
        }
        shoot("picker-gifs-loading", listOf(ShotSpec())) {
            OnvoSheet({}, SheetStyle.Tall) { GifSheetContent(PagedState(phase = PagedPhase.Loading), "", {}, {}, {}, {}, {}) }
        }
    }

    @Test
    fun `voice notes`() {
        val levels = List(200) { abs(sin(it * 0.21f) * sin(it * 0.05f)) }
        shoot("voice", listOf(ShotSpec(height = 640), ShotSpec(height = 640, isDark = false, language = "ar"))) {
            Column(
                Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RecordingBar(23_400, levels, true, {}, {})
                RecordingBar(400, levels.take(6), true, {}, {})
                VoiceNotePlayer(
                    "1",
                    "https://a.example/1.m4a",
                    30_000,
                    Waveform.of(levels),
                    Modifier.background(OnvoTheme.colors.bubble, OnvoShape.bubble).padding(8.dp),
                    player = sound,
                )
                VoiceNotePlayer(
                    "2",
                    "https://a.example/2.m4a",
                    7_000,
                    Waveform.of(levels),
                    Modifier.background(OnvoTheme.colors.action, OnvoShape.bubble).padding(8.dp),
                    isOwn = true,
                    player = sound,
                )
                for (phase in listOf(RecorderPhase.TooShort, RecorderPhase.Denied, RecorderPhase.Blocked, RecorderPhase.Broken)) {
                    RecorderNote(phase, {}, {})
                }
            }
        }
    }
}
