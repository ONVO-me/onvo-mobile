package me.onvo.feature.player.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.flow
import me.onvo.feature.player.Clockwork
import me.onvo.feature.player.playTest
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.ReleaseNotice

class ReleaseWatcherTest {
    private var opened = 0
    private var restarts = 0

    private fun watcher(
        clock: Clockwork,
        answer: ReleaseNotice? = null,
        error: Exception? = null,
    ) = ReleaseWatcher(
        clock.scope,
        follow = {
            flow {
                opened += 1
                answer?.let { emit(it) }
                error?.let { throw it }
            }
        },
        time = clock.time,
        pauseBetweenStreams = { 30.seconds },
    ).apply {
        onRestart = { restarts += 1 }
        run(PlayGame(id = "g", version = 3, title = "G"))
    }

    @Test
    fun theStreamOpensAfterTheStartAndAgainAfterItEnded() = playTest { clock ->
        val watcher = watcher(clock, ReleaseNotice(3), IllegalStateException("lost"))
        watcher.setStreaming(true)
        clock.pass(1)
        assertEquals(0, opened)
        clock.pass(1)
        assertEquals(1, opened)
        assertNull(watcher.notice.value, "The build that runs is no news")
        clock.pass(31)
        assertEquals(2, opened)
        watcher.setStreaming(false)
        clock.pass(100)
        assertEquals(2, opened)
    }

    @Test
    fun anUnpublishedGameIsNotAskedForAgain() = playTest { clock ->
        watcher(clock, error = PlayCatalog.NoReleases()).setStreaming(true)
        clock.pass(600)
        assertEquals(1, opened)
    }

    @Test
    fun laterHidesOneVersion() = playTest { clock ->
        val watcher = watcher(clock)
        watcher.receive(ReleaseNotice(4))
        assertEquals(4, watcher.notice.value?.version)
        watcher.dismiss()
        watcher.receive(ReleaseNotice(4))
        assertNull(watcher.notice.value)
        watcher.receive(ReleaseNotice(5))
        assertEquals(5, watcher.notice.value?.version)
    }

    /** The clock of the phone may run ahead, so the announced moment seems close or over. */
    @Test
    fun anAnnouncedRestartGivesEverybodyTheWholeWarning() = playTest { clock ->
        for (announced in listOf(-40, 3, 600)) {
            restarts = 0
            val watcher = watcher(clock)
            watcher.receive(ReleaseNotice(4, clock.inSeconds(announced)))
            watcher.dismiss()
            watcher.receive(ReleaseNotice(5))
            assertEquals(4, watcher.notice.value?.version)
            clock.pass(14)
            assertEquals(0, restarts)
            clock.pass(2)
            assertEquals(1, restarts)
            watcher.stop()
        }
    }

    @Test
    fun aPrivateBuildHasNoReleases() = playTest { clock ->
        val watcher = watcher(clock)
        watcher.run(PlayGame(id = "link_x", version = 3, title = "G", isPreview = true))
        watcher.receive(ReleaseNotice(4))
        assertNull(watcher.notice.value)
    }
}
