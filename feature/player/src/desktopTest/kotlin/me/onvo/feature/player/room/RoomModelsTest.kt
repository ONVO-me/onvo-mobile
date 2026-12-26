package me.onvo.feature.player.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.domain.games.GameAddress
import me.onvo.feature.player.Treehouse
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomSnapshot

private class TestDesk : RoomDesk {
    override var room: RoomSnapshot? = null
    override var hasAccount = true
    val created = mutableListOf<RoomOptions>()
    val joined = mutableListOf<Pair<String, RoomJoinOptions>>()
    val performed = mutableListOf<RoomCommand>()
    var refusal: PlayError? = null
    var list = emptyList<RoomListing>()
    var info = Treehouse.listing()

    /** Holds answers back until it is completed. */
    var gate: CompletableDeferred<Unit>? = null

    override fun create(options: RoomOptions) {
        created += options
    }

    override fun join(
        id: String,
        options: RoomJoinOptions,
    ) {
        joined += id to options
    }

    override suspend fun rooms() = answer { list }

    override suspend fun info(id: String) = answer { info.copy(id = id) }

    override suspend fun benefits(): RoomBenefits = answer { throw PlayError("unavailable") }

    override suspend fun perform(command: RoomCommand) {
        performed += command
        answer { }
        if (command is RoomCommand.Channels) room = room?.copy(channels = command.channels)
    }

    private suspend fun <T> answer(value: () -> T): T {
        gate?.await()
        refusal?.let { throw it }
        return value()
    }
}

private class Recorder : Haptics {
    val felt = mutableListOf<Haptic>()

    override fun play(haptic: Haptic) {
        felt += haptic
    }
}

class RoomFormModelTest {
    private val desk = TestDesk()
    private val haptics = Recorder()
    private val form = RoomFormModel(desk, haptics) { "7F2A" }
    private val now get() = form.state.value

    @Test
    fun `new limits keep what the player chose`() {
        form.setLimits(RoomDraft.Limits("Moss", 4, 1, allowsGuests = true))
        assertEquals(4, now.draft.seats)
        form.setLimits(RoomDraft.Limits("Moss", 8, 1, allowsGuests = true))
        assertEquals(8, now.draft.seats, "nobody touched the seats")
        form.edit(now.draft.copy(seats = 3))
        form.setLimits(RoomDraft.Limits("Moss", 16, 1, allowsGuests = true))
        assertEquals(3, now.draft.seats)
    }

    @Test
    fun `a wrong code is said before anything is sent`() {
        form.edit(now.draft.copy(visibility = RoomDraft.Visibility.Code, code = "ab"))
        form.create()
        assertTrue(desk.created.isEmpty())
        assertNotNull(now.error(null))
        assertEquals(listOf(Haptic.Failure), haptics.felt)
        form.edit(now.draft.copy(code = "moss-24"))
        assertNull(now.error(null), "typing takes the complaint away")
        form.create()
        assertEquals("moss-24", desk.created.single().code)
    }

    @Test
    fun `an old refusal does not follow to another room`() {
        val refusal = PlayError("room_full")
        form.open("a")
        form.join()
        assertNotNull(now.error(refusal))
        form.open("b")
        assertNull(now.error(refusal))
    }

    @Test
    fun `the owner needs no code and no identity`() = runTest {
        desk.info = Treehouse.listing().copy(requiresCode = true, claimOwner = true)
        form.setAnonymous(true)
        form.open("mine")
        form.refreshInvite()
        form.join()
        assertEquals("mine" to RoomJoinOptions(), desk.joined.single())
    }

    @Test
    fun `a code goes along and guests are never anonymous`() = runTest {
        desk.info = Treehouse.listing().copy(requiresCode = true)
        desk.hasAccount = false
        form.setAnonymous(true)
        form.open("room")
        form.refreshInvite()
        form.join()
        assertTrue(desk.joined.isEmpty(), "the code is missing")
        form.setInviteCode(" moss-24 ")
        form.join()
        assertEquals("room" to RoomJoinOptions(code = "moss-24"), desk.joined.single())
    }

    @Test
    fun `a nickname goes along only without a profile`() = runTest {
        form.open("room")
        form.refreshInvite()
        form.setNickname(" Sea  fox ")
        form.join()
        assertNull(
            desk.joined
                .last()
                .second.guestName,
            "the profile is shown",
        )
        form.setAnonymous(true)
        form.join()
        assertEquals(
            "Sea fox",
            desk.joined
                .last()
                .second.guestName,
        )
        form.setNickname("@maya")
        form.join()
        assertEquals(2, desk.joined.size, "it could be taken for an account")
        assertNotNull(now.error(null))
        form.create()
        assertTrue(desk.created.isEmpty())
        form.setNickname("  ")
        form.create()
        assertNull(desk.created.single().guestName, "it may stay empty")
    }

    @Test
    fun `a reserved seat keeps its name or gets another`() = runTest {
        desk.info = Treehouse.listing().copy(claimOwner = true, claimAnonymous = true, guestName = "Sea fox")
        form.open("mine")
        form.refreshInvite()
        assertTrue(now.asksForNickname(hasAccount = true))
        assertEquals("Sea fox", now.nickname)
        form.setNickname("")
        form.refreshInvite()
        assertEquals("", now.nickname, "the owner took it away")
        desk.info = desk.info.copy(hostReturnAt = 2e12)
        form.refreshInvite()
        assertFalse(now.asksForNickname(hasAccount = true), "the host is known in there")
    }

    @Test
    fun `a late answer does not fill another invitation`() = runTest {
        val gate = CompletableDeferred<Unit>()
        desk.gate = gate
        form.open("a")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { form.refreshInvite() }
        form.open("b")
        gate.complete(Unit)
        job.join()
        assertNull(now.invite?.room)
    }

    @Test
    fun `rooms on the screen survive a failed refresh`() = runTest {
        desk.list = listOf(Treehouse.listing("a"))
        form.refreshRooms()
        desk.refusal = PlayError("offline")
        form.refreshRooms()
        assertEquals(listOf("a"), now.loadedRooms?.map { it.id })
    }

    @Test
    fun `the first failure is said`() = runTest {
        desk.refusal = PlayError("offline")
        form.refreshRooms()
        assertEquals(RoomFormState.Rooms.Failed, now.rooms)
    }

    @Test
    fun `only invitations to ONVO are pasted`() {
        val here = GameAddress.Room("moss", ROOM).url()
        val elsewhere = GameAddress.Room("dune", ROOM).url()
        assertEquals(Pasted.ThisGame, form.paste("  $here\n", "moss"))
        assertEquals(ROOM, now.invite?.id)
        assertIs<Pasted.Elsewhere>(form.paste(elsewhere, "moss"))
        for (bad in listOf("", "hello", "https://evil.example/games/moss/play?room=room-1", "javascript:alert(1)")) {
            assertEquals(Pasted.Invalid, form.paste(bad, "moss"), bad)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RoomControlModelTest {
    private val desk = TestDesk().apply { room = Treehouse.snapshot() }
    private val haptics = Recorder()

    @Test
    fun `a switch moves at once and goes back when the room refuses`() = runTest {
        val control = RoomControlModel(desk, backgroundScope, haptics)
        val gate = CompletableDeferred<Unit>()
        desk.gate = gate
        desk.refusal = PlayError("forbidden")
        control.set(RoomSwitch.Chat, false)
        runCurrent()
        assertFalse(control.state.value.value(RoomSwitch.Chat, now = true))
        gate.complete(Unit)
        runCurrent()
        assertTrue(control.state.value.value(RoomSwitch.Chat, now = true))
        assertNotNull(control.state.value.error)
        assertEquals(listOf(Haptic.Failure), haptics.felt)
        advanceTimeBy(6_100)
        assertNull(control.state.value.error, "it leaves by itself")
    }

    @Test
    fun `a running command is not sent twice`() = runTest {
        val control = RoomControlModel(desk, backgroundScope, haptics)
        val gate = CompletableDeferred<Unit>()
        desk.gate = gate
        repeat(3) { control.run("kick/cleo", RoomCommand.Kick("cleo"), Haptic.Warning) }
        runCurrent()
        assertTrue(control.state.value.isBusy("kick/cleo"))
        gate.complete(Unit)
        runCurrent()
        assertEquals(1, desk.performed.size)
        assertEquals(listOf(Haptic.Warning), haptics.felt)
        assertFalse(control.state.value.isBusy("kick/cleo"))
    }

    @Test
    fun `quick channel changes build on each other`() = runTest {
        val control = RoomControlModel(desk, backgroundScope, haptics)
        control.edit(ChannelEdit.Add("a", "Red"))
        control.edit(ChannelEdit.Add("b", "Blue"))
        control.edit(ChannelEdit.Chat(RoomChannels.Chat.Both))
        runCurrent()
        val last = assertIs<RoomCommand.Channels>(desk.performed.last())
        assertEquals(listOf("Red", "Blue"), last.channels.groups.map { it.label })
        assertEquals(RoomChannels.Chat.Both, last.channels.chat)
    }

    @Test
    fun `answers to the last room do not matter in the next`() = runTest {
        val control = RoomControlModel(desk, backgroundScope, haptics)
        val gate = CompletableDeferred<Unit>()
        desk.gate = gate
        desk.refusal = PlayError("forbidden")
        control.run("lock", RoomCommand.Lock(true))
        runCurrent()
        control.reset()
        gate.complete(Unit)
        runCurrent()
        assertNull(control.state.value.error)
    }

    @Test
    fun `voice without Plus says what it needs`() = runTest {
        val control = RoomControlModel(desk, backgroundScope, haptics)
        desk.refusal = PlayError("voice_plus_required")
        control.set(RoomSwitch.Voice, true)
        runCurrent()
        assertTrue(control.state.value.needsPlus)
    }
}

private const val ROOM = "1f0c9a527c1e4b0a9d3f"
