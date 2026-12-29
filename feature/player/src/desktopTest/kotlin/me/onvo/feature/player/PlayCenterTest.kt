package me.onvo.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.play.RoomJoinOptions
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.play.createRoom
import me.onvo.domain.play.join
import me.onvo.domain.play.play
import me.onvo.domain.rooms.Room
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.service.RoomNews
import me.onvo.feature.player.session.AppState
import me.onvo.feature.player.session.MemoryPreferences
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomWait

class PlayCenterTest {
    private fun CenterBench.running(id: String = "moss") {
        center.play(id)
        clock.eventually("the game runs") { center.session.value?.phase == PlayPhase.Running }
    }

    private fun CenterBench.inRoom(link: TestLink = TestLink(TestRoom.snapshot())): TestLink {
        open(link)
        center.join("room", "moss")
        clock.eventually("the seat") { center.nowPlaying.value?.roomId == "room" }
        return link
    }

    @Test
    fun twoQuickTapsLeaveOneGame() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.launcher.download = CompletableDeferred()
        bench.center.play("moss")
        val first = bench.center.session.value
        bench.center.play("fern")
        assertNotSame(first, bench.center.session.value)
        assertNull(bench.center.pendingSwitch.value)
        bench.launcher.download?.complete(Unit)
        clock.eventually("the second game runs") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertEquals(
            "fern",
            bench.center.nowPlaying.value
                ?.gameId,
        )
        assertEquals(1, bench.hosts.made.size)
    }

    @Test
    fun theRunningGameIsBroughtBackAndNotRestarted() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        val session = bench.center.session.value
        bench.center.minimize()
        assertEquals(PlayStage.Minimized, bench.center.stage.value)
        assertEquals(
            GameHost.Presence.Paused,
            bench.hosts.made
                .single()
                .presence,
        )
        bench.center.play("moss")
        assertEquals(PlayStage.FullScreen, bench.center.stage.value)
        assertSame(session, bench.center.session.value)
        assertEquals(
            GameHost.Presence.Interactive,
            bench.hosts.made
                .single()
                .presence,
        )
    }

    @Test
    fun aGameThatIsMinimizedWhileItLoadsStartsAndThenSleeps() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.launcher.download = CompletableDeferred()
        bench.center.play("moss")
        bench.center.minimize()
        bench.launcher.download?.complete(Unit)
        clock.eventually("the game runs") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertEquals(
            GameHost.Presence.Paused,
            bench.hosts.made
                .single()
                .presence,
        )
    }

    @Test
    fun closingLetsGoOfEverything() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        bench.center.close()
        assertEquals(PlayStage.None, bench.center.stage.value)
        assertNull(bench.center.session.value)
        assertNull(bench.center.nowPlaying.value)
        assertNull(bench.system.room)
        assertTrue(
            bench.hosts.made
                .single()
                .isTornDown,
        )
        clock.eventually("the seat is free") { link.hasLeft }
    }

    @Test
    fun anotherSignInEndsTheGame() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        bench.emit(bench.account.changes)
        assertNotNull(bench.center.session.value)
        bench.account.id = "somebody else"
        bench.emit(bench.account.changes)
        assertNull(bench.center.session.value)
    }

    @Test
    fun aRoomIsNotLeftWithoutAQuestion() = playTest { clock ->
        val bench = CenterBench(clock)
        val first = bench.inRoom()
        bench.center.play("fern")
        assertEquals(
            "fern",
            bench.center.pendingSwitch.value
                ?.gameId,
        )
        assertEquals(
            "room",
            bench.center.nowPlaying.value
                ?.roomId,
        )
        bench.center.cancelSwitch()
        assertNull(bench.center.pendingSwitch.value)
        bench.center.join("room", "moss")
        assertNull(bench.center.pendingSwitch.value, "It is the same room")

        val second = TestLink(TestRoom.snapshot(listing = TestRoom.listing().copy(id = "other", name = "Cellar")))
        bench.open(second)
        bench.center.join("other", "moss")
        assertNotNull(bench.center.pendingSwitch.value)
        bench.center.confirmSwitch()
        assertEquals(RoomEntryStatus.Entering(creating = false), bench.center.roomEntry.value)
        clock.eventually("the next room") {
            bench.center.nowPlaying.value
                ?.roomId == "other"
        }
        assertTrue(first.hasLeft)
        assertEquals(RoomEntryStatus.Idle, bench.center.roomEntry.value)
    }

    @Test
    fun sheetsFollowTheWayIntoARoom() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        val door = CompletableDeferred<Unit>()
        bench.launcher.service.entrance = { _, progress ->
            progress(RoomWait.Queue(3))
            door.await()
            throw PlayError("bad_code")
        }
        bench.center.createRoom(RoomOptions("Treehouse"), "moss")
        assertEquals(RoomEntryStatus.Entering(creating = true), bench.center.roomEntry.value)
        clock.eventually("the queue") { bench.center.roomEntry.value == RoomEntryStatus.Queued(3) }
        door.complete(Unit)
        clock.eventually("the refusal") { bench.center.roomEntry.value is RoomEntryStatus.Failed }
        assertEquals(RoomEntryStatus.Failed("bad_code", "player.error.bad_code"), bench.center.roomEntry.value)
        bench.center.cancelRoomEntry()
        assertEquals(RoomEntryStatus.Idle, bench.center.roomEntry.value)
    }

    @Test
    fun aGameThatDoesNotStartEndsTheWayIntoItsRoom() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.launcher.failure = PlayFailure.Offline
        bench.center.join("room", "moss")
        clock.eventually("the failure") { bench.center.roomEntry.value is RoomEntryStatus.Failed }
        assertNull(assertIs<RoomEntryStatus.Failed>(bench.center.roomEntry.value).code)
        assertEquals(
            PlayPhase.Failed(PlayFailure.Offline),
            bench.center.session.value
                ?.phase,
        )
        assertNull(bench.system.room, "Nothing goes on outside the app")
    }

    @Test
    fun theHostEndsTheRoomAndHearsWhenThatFails() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        link.refusal = PlayError("offline")
        assertFalse(clock.answer { bench.center.endRoom() })
        link.refusal = null
        assertTrue(clock.answer { bench.center.endRoom() })
        assertEquals(listOf<RoomCommand>(RoomCommand.End, RoomCommand.End), link.commands)
        link.change(link.room.copy(hostID = "ben"))
        clock.eventually("the new host") {
            bench.center.nowPlaying.value
                ?.isHost == false
        }
        assertFalse(clock.answer { bench.center.endRoom() })
    }

    @Test
    fun anInvitationNeedsARoom() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.running()
        bench.center.minimize()
        bench.center.showInvite()
        assertEquals(PlayStage.Minimized, bench.center.stage.value)
        bench.inRoom()
        bench.center.minimize()
        bench.center.showInvite()
        assertEquals(PlayStage.FullScreen, bench.center.stage.value)
        assertEquals(
            PlayerPanel.Invite,
            bench.center.session.value
                ?.state
                ?.value
                ?.panel,
        )
    }

    @Test
    fun theRoomGoesOnOutsideTheAppAndTellsWhatHappens() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        assertEquals("Treehouse", bench.system.room?.roomName)
        assertTrue(bench.system.room?.isHost == true)
        bench.system.appState.value = AppState.Background
        clock.settle()
        assertEquals(
            GameHost.Presence.Covered,
            bench.hosts.made
                .single()
                .presence,
        )
        assertFalse(
            bench.hosts.made
                .single()
                .isAsleep,
            "Others may depend on this page",
        )
        link.end("host_timeout")
        clock.eventually("the end") { bench.system.room == null }
        assertEquals(listOf<RoomNews>(RoomNews.Ended("Treehouse")), bench.system.news)
        assertTrue(
            bench.hosts.made
                .single()
                .isAsleep,
        )
    }

    @Test
    fun leavingFromTheNotificationKeepsTheGame() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        bench.system.appState.value = AppState.Background
        clock.settle()
        bench.system.commands.onLeave()
        clock.eventually("the free seat") { link.hasLeft && bench.system.room == null }
        assertNotNull(bench.center.session.value)
    }

    @Test
    fun swipingTheAppAwayLeavesAndTellsTheHost() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        bench.emit(bench.system.taskRemoved)
        assertEquals(listOf<RoomNews>(RoomNews.HostAway("Treehouse")), bench.system.news)
        assertNull(bench.center.session.value)
        clock.eventually("the free seat") { link.hasLeft }
    }

    @Test
    fun aNewNetworkReconnectsAtOnce() = playTest { clock ->
        val bench = CenterBench(clock)
        val link = bench.inRoom()
        bench.emit(bench.system.networkChanges)
        clock.eventually("the try") { link.reconnects == 1 }
    }

    @Test
    fun aSeatOutlivesTheApp() = playTest { clock ->
        val preferences = MemoryPreferences()
        val catalog = TestCatalog(testGame())
        catalog.rooms = mapOf("room" to Room("room", "Treehouse", capacity = 4, occupied = 3, playing = 3))
        CenterBench(clock, preferences, catalog).inRoom()
        clock.pass(1200)

        // The system ended the process, so nobody said goodbye.
        val next = CenterBench(clock, preferences, catalog)
        assertEquals(
            "room",
            next.center.returnable.value
                ?.roomId,
        )
        assertTrue(
            next.center.returnable.value
                ?.isHost == true,
        )
        next.open(TestLink(TestRoom.snapshot()))
        next.center.takeSeatBack()
        assertNull(next.center.returnable.value)
        clock.eventually("the seat") {
            next.center.nowPlaying.value
                ?.roomId == "room"
        }

        next.center.close()
        assertNull(CenterBench(clock, preferences, catalog).center.returnable.value, "Leaving is meant")
    }

    @Test
    fun aNicknameReachesTheRoomAndComesBackWithTheSeat() = playTest { clock ->
        val preferences = MemoryPreferences()
        val catalog = TestCatalog(testGame())
        catalog.rooms = mapOf("room" to Room("room", "Treehouse", capacity = 4, occupied = 3, playing = 3))
        val members = listOf(RoomMember("ana", anonymous = true, guestName = "Fox"), RoomMember("ben"))
        val first = CenterBench(clock, preferences, catalog)
        first.open(TestLink(TestRoom.snapshot(members = members)))
        first.center.join("room", "moss", RoomJoinOptions(anonymous = true, guestName = "Fox"))
        clock.eventually("the seat") {
            first.center.nowPlaying.value
                ?.roomId == "room"
        }
        assertEquals(
            "Fox",
            first.launcher.service.joined
                ?.guestName,
        )

        val next = CenterBench(clock, preferences, catalog)
        next.open(TestLink(TestRoom.snapshot(members = members)))
        next.center.takeSeatBack()
        clock.eventually("the seat again") {
            next.center.nowPlaying.value
                ?.roomId == "room"
        }
        assertEquals(
            "Fox",
            next.launcher.service.joined
                ?.guestName,
        )
        assertEquals(
            true,
            next.launcher.service.joined
                ?.anonymous,
        )
    }

    @Test
    fun anOldSeatOrOneOfSomebodyElseIsForgotten() = playTest { clock ->
        val preferences = MemoryPreferences()
        val catalog = TestCatalog(testGame())
        catalog.rooms = mapOf("room" to Room("room", "Treehouse", capacity = 4, occupied = 3, playing = 3))
        CenterBench(clock, preferences, catalog).inRoom()
        val text = assertNotNull(preferences["seat"])
        preferences["seat"] = text.replace("\"account\":\"member\"", "\"account\":\"other\"")
        assertNull(CenterBench(clock, preferences, catalog).center.returnable.value)
        assertNull(preferences["seat"])
    }

    @Test
    fun onlyFreeDownloadsHappenAhead() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.center.prefetch("moss")
        bench.center.prefetch("nobody knows")
        bench.system.allowsPrefetch = false
        bench.center.prefetch("fern")
        assertEquals(listOf("moss"), bench.launcher.prefetched)
    }

    @Test
    fun warmUpDelegatesToHostFactory() = playTest { clock ->
        val bench = CenterBench(clock)
        assertEquals(0, bench.hosts.warmUps)
        bench.center.warmUp()
        assertEquals(1, bench.hosts.warmUps)
    }

    @Test
    fun aDownloadIsRemovedAndDoesNotComeBackByItself() = playTest { clock ->
        val bench = CenterBench(clock)
        val sizes = mutableListOf<Long?>()
        clock.scope.launch { bench.center.downloadSize("moss").collect { sizes += it } }
        bench.running()
        assertFalse(clock.answer { bench.center.removeDownload("moss") }, "Somebody plays it")
        bench.center.close()
        bench.launcher.inUse = 2
        assertTrue(clock.answer(seconds = 2) { bench.center.removeDownload("moss") })
        assertEquals(listOf(null, 2048L, null), sizes)
        bench.center.prefetch("moss")
        assertEquals(emptyList(), bench.launcher.prefetched)
    }

    @Test
    fun aPrivateBuildHasNoRooms() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.center.open(PlayRequest("moss", previewVersion = 7))
        clock.eventually("the build runs") {
            bench.center.session.value
                ?.phase == PlayPhase.Running
        }
        assertFalse(assertNotNull(bench.center.session.value).state.value.isOnline)
    }

    @Test
    fun theLaunchScreenShowsWhatFailed() = playTest { clock ->
        val bench = CenterBench(clock)
        bench.hosts.starts = false
        bench.center.play("moss")
        clock.eventually("the page") { bench.hosts.made.size == 1 }
        clock.pass(29)
        assertIs<PlayPhase.Preparing>(
            bench.center.session.value
                ?.phase,
        )
        clock.pass(2)
        assertEquals(
            PlayPhase.Failed(PlayFailure.StartFailed),
            bench.center.session.value
                ?.phase,
        )
        assertFalse(
            bench.hosts.made
                .single()
                .hasPage,
        )
        clock.scope.launch { bench.center.play("moss") }
        assertEquals(2, bench.launcher.launches, "A failed game starts over")
    }
}
