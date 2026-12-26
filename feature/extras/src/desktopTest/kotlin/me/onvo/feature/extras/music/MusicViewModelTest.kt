package me.onvo.feature.extras.music

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.media.track
import me.onvo.feature.extras.FakeCatalog
import me.onvo.feature.extras.FakePlayer
import me.onvo.feature.extras.song

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelTest {
    private val player = FakePlayer()
    private val songs = listOf(song("a"), song("b", hasPreview = false), song("c"))
    private val catalog = FakeCatalog { _, _ -> AppResult.success(songs) }

    @BeforeTest
    fun start() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun end() = Dispatchers.resetMain()

    @Test
    fun `only the last word somebody types is asked for`() = runTest {
        val model = MusicViewModel(null, catalog, player)
        for (text in listOf("n", "ni", "nig", "nigh", "night ")) model.onIntent(MusicIntent.Type(text))
        advanceUntilIdle()
        assertEquals(listOf("night"), catalog.asked)
        assertEquals(
            songs,
            model.state.value.search.results.value
                ?.toList(),
        )
        model.onIntent(MusicIntent.Type(""))
        advanceUntilIdle()
        assertEquals(LoadState.Idle, model.state.value.search.results)
    }

    @Test
    fun `a page that is opened with a word searches at once`() = runTest {
        val model = MusicViewModel("night", catalog, player)
        advanceUntilIdle()
        assertEquals("night", model.state.value.search.query)
        assertEquals(listOf("night"), catalog.asked)
    }

    @Test
    fun `a tap plays the list and leaves out what has no preview`() = runTest {
        val model = MusicViewModel("night", catalog, player)
        advanceUntilIdle()
        model.onIntent(MusicIntent.Play(songs[2]))
        assertEquals(
            listOf("a", "c"),
            player.state.value.queue
                .map { it.id },
        )
        assertEquals(
            "c",
            player.state.value.current
                ?.id,
        )
        model.onIntent(MusicIntent.Play(songs[2]))
        assertEquals(false, player.state.value.isPlaying)
    }

    @Test
    fun `a song without a preview opens at its service`() = runTest {
        val model = MusicViewModel("night", catalog, player)
        advanceUntilIdle()
        model.onIntent(MusicIntent.Play(songs[1]))
        assertEquals("https://open.spotify.com/track/b", assertIs<MusicEffect.OpenSong>(model.effects.first()).url)
        model.onIntent(MusicIntent.Play(song("x", hasPreview = false, url = null)))
        assertTrue(assertIs<MusicEffect.Say>(model.effects.first()).isError)
    }

    @Test
    fun `an error can be tried again`() = runTest {
        catalog.answer = { _, _ -> AppResult.failure(AppError.Network.NoConnection()) }
        val model = MusicViewModel("night", catalog, player)
        advanceUntilIdle()
        assertIs<LoadState.Failed>(model.state.value.search.results)
        catalog.answer = { _, _ -> AppResult.success(songs) }
        model.onIntent(MusicIntent.Retry)
        advanceUntilIdle()
        assertIs<LoadState.Loaded<*>>(model.state.value.search.results)
    }

    @Test
    fun `more of an artist is asked for once and only when somebody looks`() = runTest {
        player.play(listOfNotNull(song("a", artist = "Nova, Friend").track, song("b", artist = "Nova").track))
        val model = NowPlayingViewModel(player, catalog)
        advanceUntilIdle()
        assertEquals(emptyList(), catalog.asked)
        model.onIntent(NowPlayingIntent.Show(NowPlayingTab.Related))
        advanceUntilIdle()
        player.next()
        advanceUntilIdle()
        assertEquals(listOf("Nova"), catalog.asked)
        val related = assertIs<LoadState.Loaded<*>>(model.state.value.related)
        assertEquals(2, (related.content as List<*>).size)
    }

    @Test
    fun `a song of the artist plays now and the queue goes on after it`() = runTest {
        player.play(listOfNotNull(song("a").track, song("b").track))
        val model = NowPlayingViewModel(player, catalog)
        model.onIntent(NowPlayingIntent.PlayRelated(checkNotNull(song("c").track)))
        assertEquals(
            "c",
            player.state.value.current
                ?.id,
        )
        assertEquals(
            listOf("a", "c", "b"),
            player.state.value.queue
                .map { it.id },
        )
    }
}
