package me.onvo.feature.player.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.domain.play.join
import me.onvo.domain.play.play
import me.onvo.feature.player.CenterBench
import me.onvo.feature.player.TestLink
import me.onvo.feature.player.TestRoom
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.playTest

/** What happens to a game when its page is gone. */
class GameRunTest {
    private fun CenterBench.running() {
        center.play("moss")
        clock.eventually("the game runs") { center.session.value?.phase == PlayPhase.Running }
    }

    @Test
    fun aPageThatDiesInFrontOfThePlayerSaysSo() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        bench.hosts.made
            .single()
            .die()
        assertEquals(
            PlayPhase.Failed(PlayFailure.Stopped),
            bench.center.session.value
                ?.phase,
        )
        bench.center.session.value
            ?.reload()
        clock.eventually("the game runs again") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertEquals(1, bench.hosts.made.size, "Only the page is new")
        assertEquals(
            2,
            bench.hosts.made
                .single()
                .loads,
        )
    }

    @Test
    fun aPageThatDiesUnseenComesBackWithThePlayer() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        bench.center.minimize()
        val host = bench.hosts.made.single()
        host.die()
        assertFalse(host.hasPage)
        assertEquals(1, host.loads)
        bench.center.expand()
        clock.eventually("the game runs again") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertEquals(GameHost.Presence.Interactive, host.presence)
    }

    @Test
    fun aRoomGetsItsPageBackOnceWithoutThePlayer() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.open(TestLink(TestRoom.snapshot()))
        bench.center.join("room", "moss")
        clock.eventually("the seat") {
            bench.center.nowPlaying.value
                ?.roomId == "room"
        }
        bench.center.minimize()
        val host = bench.hosts.made.single()
        host.die()
        clock.eventually("the page is back") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertEquals(2, host.loads)
        assertEquals(GameHost.Presence.Hidden, host.presence)
        host.die()
        assertFalse(host.hasPage, "It does not go round in circles")
        assertEquals(
            "room",
            bench.center.nowPlaying.value
                ?.roomId,
        )
    }

    @Test
    fun aSleepingGameGivesItsMemoryBack() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        val host = bench.hosts.made.single()
        bench.emit(bench.system.memoryPressure)
        assertTrue(host.hasPage, "Somebody plays it")
        bench.center.minimize()
        bench.emit(bench.system.memoryPressure)
        assertFalse(host.hasPage)
        bench.center.expand()
        clock.eventually("the game runs again") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
    }
}
