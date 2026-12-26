package me.onvo.shared.cards.invite

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.people.Author
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.InvitesRepository
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.shared.cards.Sample
import me.onvo.shared.cards.unused

@OptIn(ExperimentalCoroutinesApi::class)
class RoomErrandsTest {
    private val game = Sample.games[0]
    private val room = Room("0a".repeat(10), "Laps", 8, 1, 1)
    private val source = InviteSource.Message("9")
    private val playing = MutableStateFlow<NowPlaying?>(null)
    private val entry = MutableStateFlow<RoomEntryStatus>(RoomEntryStatus.Idle)
    private val session = MutableStateFlow<SessionState>(SessionState.Member(Author("1", "nora")))
    private val attached = mutableListOf<Pair<InviteSource, String>>()
    private val sent = mutableListOf<OutboxMessage>()
    private var attachResult = AttachResult.Done
    private var answers = ArrayDeque<EmptyResult<AppError>>()

    private fun TestScope.errands() = RoomErrands(
        scope = backgroundScope,
        play =
            object : PlayCenter by unused() {
                override val nowPlaying = playing
                override val roomEntry = entry
                override val pendingSwitch = MutableStateFlow<PlayRequest?>(null)
            },
        games =
            object : GamesRepository by unused() {
                override fun peek(id: String) = game
            },
        rooms =
            object : RoomsRepository by unused() {
                override suspend fun check(
                    game: Game,
                    room: String,
                ): RoomCheck = RoomCheck.Found(RoomDetails(this@RoomErrandsTest.room))
            },
        invites =
            object : InvitesRepository by unused() {
                override suspend fun attach(
                    source: InviteSource,
                    room: String,
                    isNew: Boolean,
                ): AttachResult = attachResult.also { attached += source to room }
            },
        outbox = {
            object : ChatOutbox by unused() {
                override suspend fun deliver(
                    message: OutboxMessage,
                    storyId: String?,
                ): EmptyResult<AppError> {
                    sent += message
                    return answers.removeFirstOrNull() ?: AppResult.success(Unit)
                }
            }
        },
        session =
            object : SessionStore by unused() {
                override val state = session
            },
    )

    private fun seat(
        isHost: Boolean = true,
        room: String? = this.room.id,
    ) = NowPlaying(game.id, game.title, null, room, "Laps", isHost)

    @Test
    fun `the new room goes onto the invitation once`() = runTest {
        val errands = errands()
        val errand = RoomErrand(RoomErrand.Purpose.Invite(source), game.id)
        errands.begin(errand)
        runCurrent()
        playing.value = seat(room = null)
        runCurrent()
        assertEquals(emptyList(), attached)
        playing.value = seat()
        runCurrent()
        playing.value = seat().copy(people = 3)
        runCurrent()
        assertEquals(listOf<Pair<InviteSource, String>>(source to room.id), attached)
        assertEquals(RoomErrand.Result.Done(errand), errands.result.value)
        assertNull(errands.current.value)
    }

    @Test
    fun `a room that was open before and a room of somebody else are not given away`() = runTest {
        playing.value = seat()
        val errands = errands()
        errands.begin(RoomErrand(RoomErrand.Purpose.Invite(source), game.id))
        runCurrent()
        playing.value = seat(isHost = false, room = "0b".repeat(10))
        runCurrent()
        assertEquals(emptyList(), attached)
    }

    @Test
    fun `closing the form without a room ends the errand and entering a room keeps it`() = runTest {
        val errands = errands()
        val errand = RoomErrand(RoomErrand.Purpose.Invite(source), game.id)
        errands.begin(errand)
        errands.formOpened()
        entry.value = RoomEntryStatus.Entering(creating = true)
        errands.formClosed()
        advanceTimeBy(20.seconds)
        assertEquals(errand, errands.current.value)
        entry.value = RoomEntryStatus.Failed(null, "rooms.failed")
        advanceTimeBy(2.seconds)
        assertNull(errands.current.value)
        playing.value = seat()
        runCurrent()
        assertEquals(emptyList(), attached)
    }

    @Test
    fun `a chat gets one message even when the directory is slow`() = runTest {
        val errands = errands()
        answers += AppResult.failure(AppError.Network.ClientError(409))
        answers += AppResult.failure(AppError.Network.ClientError(409))
        errands.begin(RoomErrand(RoomErrand.Purpose.Chat(ChatID.Direct("2"), "Maya"), game.id))
        runCurrent()
        playing.value = seat()
        advanceTimeBy(10.seconds)
        assertEquals(3, sent.size)
        assertEquals(1, sent.map { it.id }.distinct().size)
        assertEquals(room.id, sent.last().game?.room)
    }

    @Test
    fun `a failed errand can be repeated and another account ends everything`() = runTest {
        val errands = errands()
        attachResult = AttachResult.RoomClosed
        val errand = RoomErrand(RoomErrand.Purpose.Invite(source), game.id)
        errands.begin(errand)
        runCurrent()
        playing.value = seat()
        runCurrent()
        val failed = RoomErrand.Result.Failed(errand, room.id, AttachResult.RoomClosed)
        assertEquals(failed, errands.result.value)
        attachResult = AttachResult.Done
        errands.retry(failed)
        runCurrent()
        assertEquals(RoomErrand.Result.Done(errand), errands.result.value)
        errands.begin(errand)
        session.value = SessionState.Member(Author("5", "other"))
        runCurrent()
        assertNull(errands.current.value)
        assertNull(errands.result.value)
    }
}
