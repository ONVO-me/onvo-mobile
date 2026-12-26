package me.onvo.data.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.domain.media.Track
import me.onvo.platform.media.MusicSession
import me.onvo.platform.media.SessionState
import me.onvo.platform.media.SessionTrack

@OptIn(ExperimentalCoroutinesApi::class)
class MusicPlayerTest {
    private val session = FakeSession()

    private fun track(id: String) = Track(id, "Title $id", "Artist", previewUrl = "https://music.example/$id")

    private fun test(body: TestScope.(MusicPlayerImpl) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        body(MusicPlayerImpl(session, backgroundScope))
    }

    private fun MusicPlayerImpl.ids() = state.value.queue.joinToString("") { it.id }

    @Test
    fun `a list plays from the tapped song`() = test { player ->
        player.play(listOf("a", "b", "c").map(::track), 1)
        assertEquals("abc", player.ids())
        assertEquals(
            "b",
            player.state.value.current
                ?.id,
        )
    }

    @Test
    fun `a song that stands twice in a list is there once`() = test { player ->
        player.play(listOf("a", "b", "a", "c").map(::track), 3)
        assertEquals("abc", player.ids())
        assertEquals(
            "c",
            player.state.value.current
                ?.id,
        )
    }

    @Test
    fun `next puts a song right behind the current one`() = test { player ->
        player.play(listOf("a", "b", "c", "d").map(::track), 1)
        player.playNext(track("x"))
        assertEquals("abxcd", player.ids())
        player.playNext(track("d"))
        assertEquals("abdxc", player.ids())
        player.playNext(track("a"))
        assertEquals("badxc", player.ids())
        assertEquals(
            "b",
            player.state.value.current
                ?.id,
        )
        player.playNext(track("b"))
        assertEquals("badxc", player.ids())
    }

    @Test
    fun `the first song of an empty queue plays`() = test { player ->
        player.add(track("a"))
        player.add(track("a"))
        player.add(track("b"))
        assertEquals("ab", player.ids())
        assertEquals(
            "a",
            player.state.value.current
                ?.id,
        )
    }

    @Test
    fun `taking the last song away ends the music`() = test { player ->
        player.play(listOf(track("a")))
        player.remove("z")
        assertEquals("a", player.ids())
        player.remove("a")
        assertNull(player.state.value.current)
    }

    @Test
    fun `places outside of the queue are ignored`() = test { player ->
        player.play(listOf("a", "b").map(::track))
        player.move(0, 5)
        player.move(-1, 0)
        player.skipTo(7)
        player.play(emptyList())
        assertEquals("ab", player.ids())
        assertEquals(
            "a",
            player.state.value.current
                ?.id,
        )
    }

    @Test
    fun `the next account hears nothing of the last one`() = test { player ->
        player.play(listOf(track("a")))
        player.clearSession()
        assertEquals("", player.ids())
    }
}

/** A queue that behaves like the one of the system. */
private class FakeSession : MusicSession {
    override val state = MutableStateFlow(SessionState())
    override val position = MutableStateFlow(0L)

    override fun play(
        tracks: List<SessionTrack>,
        startIndex: Int,
    ) {
        state.value = SessionState(tracks.map { it.id }.toImmutableList(), startIndex, isPlaying = true)
    }

    override fun insert(
        track: SessionTrack,
        index: Int,
    ) = edit { it.add(index, track.id) }

    override fun removeAt(index: Int) = edit { it.removeAt(index) }

    override fun move(
        from: Int,
        to: Int,
    ) = edit { it.add(to, it.removeAt(from)) }

    override fun skipTo(index: Int) = state.update { it.copy(index = index) }

    override fun toggle() = Unit

    override fun pause() = Unit

    override fun next() = Unit

    override fun previous() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun stop() {
        state.value = SessionState()
    }

    /** The current song stays current wherever it goes. */
    private fun edit(change: (MutableList<String>) -> Unit) = state.update { now ->
        val current = now.ids[now.index]
        val ids = now.ids.toMutableList().apply(change)
        now.copy(ids = ids.toImmutableList(), index = ids.indexOf(current).coerceAtLeast(0))
    }
}
