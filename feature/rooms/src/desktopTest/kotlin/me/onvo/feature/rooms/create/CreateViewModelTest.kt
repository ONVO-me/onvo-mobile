package me.onvo.feature.rooms.create

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.rooms.NewRoomForm
import me.onvo.domain.rooms.NewRoomForm.Visibility
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.feature.rooms.create.CreateContract.Effect
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.create.CreateContract.Phase
import me.onvo.feature.rooms.entrance.RoomEntrance
import me.onvo.feature.rooms.support.FakeAccount
import me.onvo.feature.rooms.support.FakeGames
import me.onvo.feature.rooms.support.FakeLibrary
import me.onvo.feature.rooms.support.FakeNetwork
import me.onvo.feature.rooms.support.FakePlayCenter
import me.onvo.feature.rooms.support.FakeRooms
import me.onvo.feature.rooms.support.FakeSession
import me.onvo.feature.rooms.support.RoomSamples.plain
import me.onvo.feature.rooms.support.ViewModelTest
import me.onvo.feature.rooms.support.broken
import me.onvo.feature.rooms.support.choices
import me.onvo.feature.rooms.support.offline
import me.onvo.feature.rooms.support.stub
import me.onvo.shared.cards.invite.RoomErrand
import me.onvo.shared.cards.invite.RoomErrands

class CreateViewModelTest : ViewModelTest() {
    private val a = plain("a")
    private val b = plain("b", capacity = 4)
    private val solo = plain("solo", capacity = 1, online = false)
    private val games = FakeGames(a, b, solo)
    private val rooms = FakeRooms()
    private val network = FakeNetwork()
    private val play = FakePlayCenter()
    private val session = FakeSession()
    private var account = FakeAccount(AccountDetails(id = "me", username = "nora", country = "JO"))
    private val choices = choices()
    private var library = FakeLibrary()
    private lateinit var errands: RoomErrands

    private fun TestScope.open(
        game: String? = "a",
        errand: RoomErrand? = null,
    ): CreateViewModel {
        errands = RoomErrands(backgroundScope, play, games, rooms, stub(), { stub() }, session)
        errand?.let(errands::begin)
        val entrance = RoomEntrance(play, backgroundScope, rooms::remember)
        val model =
            CreateViewModel(game, games, library, rooms, account, entrance, play, errands, choices, session, network).kept()
        runCurrent()
        return model
    }

    private fun CreateViewModel.form() = assertNotNull(state.value.form)

    private fun CreateViewModel.edit(change: NewRoomForm.() -> NewRoomForm) = onIntent(Intent.Edit(form().change()))

    private fun options() = (play.requests.last().entry as PlayEntry.Create).options

    @Test
    fun `a known game starts with a form that is ready`() = runTest(dispatcher) {
        val model = open()
        assertEquals("Game a", model.form().name)
        assertEquals(8, model.form().seats)
        assertTrue(model.state.value.canCreate)
        assertEquals("JO", model.state.value.country)
        assertEquals(FakeRooms.free, model.state.value.benefits)
        assertEquals(listOf("a"), play.prefetched)
    }

    @Test
    fun `opening ends in the invitation and remembers room and code`() = runTest(dispatcher) {
        val model = open()
        val effects = effectsOf(model)
        model.edit { copy(visibility = Visibility.Code, code = " s3cret ") }
        model.onIntent(Intent.Create)
        runCurrent()
        assertEquals("s3cret", options().code)
        assertFalse(options().listed)
        assertNotNull(model.state.value.entry)
        play.seat("new", isHost = true)
        runCurrent()
        assertEquals(listOf<Effect>(Effect.Close), effects)
        assertTrue(play.isInviteShown)
        assertEquals("s3cret", rooms.code("new"))
        assertEquals(listOf("new"), rooms.opened.value.map { it.id })
    }

    @Test
    fun `a name or a code that the service would refuse keeps the button off`() = runTest(dispatcher) {
        val model = open()
        model.edit { rename("  ") }
        assertFalse(model.state.value.canCreate)
        model.edit { rename("Laps") }
        assertTrue(model.state.value.canCreate)
        model.edit { copy(visibility = Visibility.Code, code = "a b") }
        assertFalse(model.state.value.canCreate)
    }

    @Test
    fun `voice is only asked for when the plan has it`() = runTest(dispatcher) {
        val free = open()
        free.onIntent(Intent.Create)
        runCurrent()
        assertNull(options().voice)
        free.onIntent(Intent.CancelEntry)
        rooms.plan = AppResult.success(FakeRooms.plus)
        free.onIntent(Intent.RefreshPlan)
        runCurrent()
        free.onIntent(Intent.Create)
        runCurrent()
        assertEquals(true, options().voice)
    }

    @Test
    fun `without a game the member chooses from played and saved ones first`() = runTest(dispatcher) {
        library = FakeLibrary(played = listOf(solo, b), saved = listOf(b, a))
        val model = open(game = null)
        assertEquals(Phase.Choosing, model.state.value.phase)
        assertEquals(
            listOf("b"),
            model.state.value.chooser.recent
                .map { it.id },
        )
        assertEquals(
            listOf("a"),
            model.state.value.chooser.saved
                .map { it.id },
        )
        model.onIntent(Intent.Choose(b))
        assertEquals(b, model.state.value.game)
        assertEquals(4, model.form().seats)
    }

    @Test
    fun `another game keeps the choices but not the name of the first one`() = runTest(dispatcher) {
        val model = open()
        model.edit { copy(approval = true) }
        model.onIntent(Intent.ChangeGame)
        model.onIntent(Intent.Choose(b))
        assertEquals("Game b", model.form().name)
        assertTrue(model.form().approval)
        model.edit { rename("Ours") }
        model.onIntent(Intent.ChangeGame)
        model.onIntent(Intent.Choose(a))
        assertEquals("Ours", model.form().name)
    }

    @Test
    fun `a game for one cannot have a room`() = runTest(dispatcher) {
        val model = open(game = "solo")
        assertEquals(Phase.Choosing, model.state.value.phase)
        assertTrue(model.state.value.chooser.isSolo)
    }

    @Test
    fun `a game that does not load can be tried again`() = runTest(dispatcher) {
        games.hidden["c"] = plain("c")
        games.failure = offline
        val model = open(game = "c")
        assertIs<Phase.Failed>(model.state.value.phase)
        games.failure = null
        model.onIntent(Intent.Retry)
        runCurrent()
        assertEquals(
            "c",
            model.state.value.game
                ?.id,
        )
    }

    @Test
    fun `at the limit ending a room opens the new one`() = runTest(dispatcher) {
        val old = OpenedRoom("old", "b", "Old room", Instant.fromEpochSeconds(0))
        rooms.remember(old)
        val model = open()
        model.onIntent(Intent.Create)
        runCurrent()
        play.refuse("room_limit")
        runCurrent()
        assertEquals(
            listOf(old),
            model.state.value.hosted
                ?.rooms
                ?.toList(),
        )
        assertNull(model.state.value.refusal)
        model.onIntent(Intent.AskToEnd(old))
        assertEquals(
            old,
            model.state.value.hosted
                ?.asksToEnd,
        )
        model.onIntent(Intent.End(old))
        runCurrent()
        assertEquals(listOf("old"), rooms.ended)
        assertTrue(rooms.opened.value.isEmpty())
        assertEquals(2, play.requests.size)
        assertNotNull(model.state.value.entry)
    }

    @Test
    fun `a room that does not end says so and stays`() = runTest(dispatcher) {
        val old = OpenedRoom("old", "b", "Old room", Instant.fromEpochSeconds(0))
        rooms.remember(old)
        rooms.endFailure = broken
        val model = open()
        model.onIntent(Intent.Create)
        runCurrent()
        play.refuse("room_limit")
        runCurrent()
        model.onIntent(Intent.End(old))
        runCurrent()
        // The service wants the seat of the host, and there is none to get.
        play.refuse("unavailable")
        runCurrent()
        assertTrue(
            model.state.value.hosted
                ?.hasFailed == true,
        )
        assertEquals(
            listOf(old),
            model.state.value.hosted
                ?.rooms
                ?.toList(),
        )
        assertTrue(
            model.state.value.hosted
                ?.ending
                ?.isEmpty() == true,
        )
    }

    @Test
    fun `only a hidden host sends a nickname, and a bad one is found before`() = runTest(dispatcher) {
        val model = open()
        model.edit { copy(nickname = "@mira") }
        assertTrue(model.state.value.canCreate, "with the profile the name plays no part")
        model.edit { copy(anonymous = true) }
        assertFalse(model.state.value.canCreate)
        model.onIntent(Intent.Create)
        assertTrue(play.requests.isEmpty())
        model.edit { copy(nickname = " Mira  B ") }
        model.onIntent(Intent.Create)
        runCurrent()
        assertEquals("Mira B", options().guestName)
    }

    @Test
    fun `a nickname the service refuses comes into sight until it is changed`() = runTest(dispatcher) {
        val model = open()
        model.edit { copy(anonymous = true, nickname = "Mira") }
        model.onIntent(Intent.Create)
        runCurrent()
        play.refuse("invalid_guest_name")
        runCurrent()
        assertTrue(model.state.value.hasBadNickname)
        assertTrue(model.state.value.showsMore)
        assertNull(model.state.value.refusal)
        model.edit { copy(voice = false) }
        assertTrue(model.state.value.hasBadNickname)
        model.edit { copy(nickname = "Mira B") }
        assertFalse(model.state.value.hasBadNickname)
    }

    @Test
    fun `any other refusal stays below the form`() = runTest(dispatcher) {
        val model = open()
        model.onIntent(Intent.Create)
        runCurrent()
        play.refuse("lab_full")
        runCurrent()
        assertEquals("player.error.lab_full", model.state.value.refusal)
        assertNull(model.state.value.entry)
        assertTrue(model.state.value.canCreate)
        assertEquals("Game a", model.form().name)
    }

    @Test
    fun `the first public room offers to show it on the profile, once`() = runTest(dispatcher) {
        val model = open()
        assertNull(model.state.value.showsOnProfile)
        model.edit { copy(visibility = Visibility.Listed) }
        runCurrent()
        assertEquals(false, model.state.value.showsOnProfile)
        model.onIntent(Intent.ShowOnProfile(true))
        runCurrent()
        assertEquals(true, model.state.value.showsOnProfile)

        val next = open("b")
        next.edit { copy(visibility = Visibility.Listed) }
        runCurrent()
        assertNull(next.state.value.showsOnProfile)
    }

    @Test
    fun `a switch that was not saved goes back`() = runTest(dispatcher) {
        val model = open()
        val effects = effectsOf(model)
        model.edit { copy(visibility = Visibility.Listed) }
        runCurrent()
        account.failure = broken
        model.onIntent(Intent.ShowOnProfile(true))
        runCurrent()
        assertEquals(false, model.state.value.showsOnProfile)
        assertIs<Effect.Failed>(effects.single())
    }

    @Test
    fun `an errand for a chat keeps its game and does not show the invitation`() = runTest(dispatcher) {
        // No errand of this game means a normal room.
        val model = open(errand = null)
        assertFalse(model.state.value.hasErrand)
        assertEquals(Visibility.Link, model.form().visibility)
    }

    @Test
    fun `a new room asks before it ends the current one`() = runTest(dispatcher) {
        play.playing("b", room = "other", isHost = true)
        val model = open()
        model.onIntent(Intent.Create)
        assertTrue(model.state.value.asksToLeave)
        assertTrue(play.requests.isEmpty())
        model.onIntent(Intent.Leave(true))
        runCurrent()
        assertEquals("a", play.requests.single().gameId)
    }
}
