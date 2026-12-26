package me.onvo.data.rooms

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.isNotFound
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.data.games.GamesWorld
import me.onvo.data.games.Reply
import me.onvo.data.games.data
import me.onvo.data.games.refusal
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.rooms.AnsweredInvite
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteAnswer
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.RoomInvite

@OptIn(ExperimentalCoroutinesApi::class)
class InvitesRepositoryTest {
    private val source = InviteSource.Message("40")
    private val path = "game-invites/message/40"
    private val room = "000045a4212cf8547bce"

    private fun invite(
        count: Int = 1,
        interested: Boolean = false,
        owner: Boolean = false,
        room: String? = null,
    ): Reply = data("""{"count":$count,"interested":$interested,"owner":$owner,"available":true,"room_id":${room?.let { "\"$it\"" }}}""")

    private fun GamesWorld.note() = AnsweredInvite.of(source, "reef", "Reef", now = wallClock(), host = AnsweredInvite.Host("Host"))

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun TestScope.watch(world: GamesWorld): MutableList<LoadState<RoomInvite>> {
        val seen = mutableListOf<LoadState<RoomInvite>>()
        backgroundScope.launch { world.invites.live(source).collect { seen += it } }
        wait(1_000)
        return seen
    }

    @Test
    fun strangersLookOnceAndPeopleWithAPartWait() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET $path") { invite() }
        val seen = watch(world)
        assertEquals(1, seen.last().value?.count)
        wait(120_000)
        assertEquals(1, world.server.calls.size)
        world.server.on("PUT $path") { invite(count = 2, interested = true) }
        assertEquals(InviteAnswer.Accepted, world.invites.setInterested(source, true, world.note()))
        assertEquals(source, world.invites.firstAnswer.value)
        wait(30_000)
        assertTrue(world.server.count("GET $path") > 1)
    }

    @Test
    fun theAnswerShowsAtOnceAndGoesBack() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET $path") { invite(count = 4) }
        val seen = watch(world)
        world.server.on("PUT $path") { refusal(409, "conflict", "Invitation is not accepting responses") }
        val answer = async { world.invites.setInterested(source, true, world.note()) }
        runCurrent()
        assertEquals(true to 5, seen.last().value?.let { it.interested to it.count })
        assertEquals(InviteAnswer.Over, answer.await())
        assertEquals(false to 4, seen.last().value?.let { it.interested to it.count })
    }

    @Test
    fun theOpenedRoomIsToldOnce() = runTest {
        val settings = KvStore(MapSettings())
        val first = GamesWorld(this, settings = settings)
        first.server.on("GET $path") { invite() }
        first.server.on("PUT $path") { invite(count = 2, interested = true) }
        watch(first)
        first.invites.setInterested(source, true, first.note())

        // After a restart nobody looks at the post, but the answer is still known.
        val world = GamesWorld(this, settings = settings)
        world.server.on("GET $path") { invite(count = 2, interested = true, room = room) }
        world.invites.checkAnswered()
        val news =
            world.invites.opened.value
                .single()
        assertEquals(room to "Host", news.room to news.invite.host?.name)
        world.invites.showed(news)
        world.invites.checkAnswered(isNews = true)
        assertTrue(
            world.invites.opened.value
                .isEmpty(),
        )
        assertEquals(1, world.server.calls.size)
    }

    @Test
    fun answersEndAfterADay() = runTest {
        val settings = KvStore(MapSettings())
        val world = GamesWorld(this, settings = settings)
        world.server.on("GET $path") { invite() }
        world.server.on("PUT $path") { invite(interested = true) }
        val screen = backgroundScope.launch { world.invites.live(source).collect { } }
        wait(1_000)
        world.invites.setInterested(source, true, world.note())
        screen.cancel()
        val asked = world.server.calls.size
        wait(25 * 3_600_000L)
        world.invites.checkAnswered(isNews = true)
        assertEquals(asked, world.server.calls.size)
    }

    @Test
    fun anInvitationThatIsOverIsFinal() = runTest {
        val world = GamesWorld(this)
        val seen = watch(world)
        assertTrue(assertIs<LoadState.Failed>(seen.last()).problem.isNotFound)
        wait(120_000)
        assertEquals(1, world.server.calls.size)
    }

    @Test
    fun tooManyQuestionsAreNoAnswer() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET $path") { refusal(429, "rate_limited", retryAfter = 20) }
        val seen = watch(world)
        assertEquals(LoadState.Loading, seen.last())
        world.server.on("GET $path") { invite() }
        wait(15_000)
        assertEquals(1, world.server.calls.size)
        wait(20_000)
        assertEquals(1, seen.last().value?.count)
    }

    @Test
    fun aNewRoomGetsAMomentToBecomeKnown() = runTest {
        val world = GamesWorld(this)
        var tries = 0
        world.server.on("PATCH $path") {
            if (++tries <
                3
            ) {
                refusal(409, "conflict", "Room is not available")
            } else {
                data("""{"updated":true}""")
            }
        }
        world.server.on("GET $path") { invite(owner = true, room = room) }
        assertEquals(AttachResult.RoomClosed, world.invites.attach(source, room))
        assertEquals(AttachResult.Done, world.invites.attach(source, room, isNew = true))
        assertEquals(
            """{"room_id":"$room"}""",
            world.server.calls
                .first()
                .body
                .toString(),
        )
        val card = world.invites.current(GameRef("reef", GameShareKind.Invite, 1), source)
        assertEquals(GameShareKind.Room to room, card.kind to card.room)
    }

    @Test
    fun theServerTellsTwoReasonsApartOnlyInItsMessage() = runTest {
        val world = GamesWorld(this)

        fun answer(
            status: Int,
            message: String,
        ) = world.server.on("PATCH $path") { refusal(status, "x", message) }
        answer(409, "Release changed")
        assertEquals(AttachResult.Outdated, world.invites.attach(source, room))
        answer(404, "Invitation not found")
        assertEquals(AttachResult.Outdated, world.invites.attach(source, room))
        answer(404, "Room not found")
        assertEquals(AttachResult.RoomClosed, world.invites.attach(source, room))
        answer(500, "Invitation")
        assertEquals(AttachResult.Failed, world.invites.attach(source, room))
    }

    @Test
    fun takingItBackLeavesAPlainGame() = runTest {
        val world = GamesWorld(this)
        world.server.on("PATCH $path") { data("""{"updated":true}""") }
        assertEquals(AttachResult.Done, world.invites.cancel(source))
        // Null is what takes the room away.
        assertEquals(
            """{"room_id":null}""",
            world.server.calls
                .single()
                .body
                .toString(),
        )
        assertEquals(GameShareKind.Game, world.invites.current(GameRef("reef", GameShareKind.Invite, 1), source).kind)
        // It was over already.
        world.server.on("PATCH $path") { refusal(404, "not_found", "Invitation not found") }
        assertEquals(AttachResult.Done, world.invites.cancel(source))
    }

    @Test
    fun aGuestIsNotAskedFor() = runTest {
        val world = GamesWorld(this, member = null)
        val seen = watch(world)
        assertIs<LoadState.Failed>(seen.last())
        assertTrue(world.server.calls.isEmpty())
    }
}
