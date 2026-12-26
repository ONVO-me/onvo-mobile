package me.onvo.domain.rooms

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest

class RoomRulesTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")

    private fun room(
        id: String,
        playing: Int = 2,
        capacity: Int = 4,
    ) = Room(id, "Room $id", capacity, occupied = playing, playing = playing)

    private fun game(
        id: String = "reef",
        version: Int = 1,
        title: String = "Reef",
        guests: Boolean = true,
        capacity: Int = 8,
        minPlayers: Int = 1,
    ) = Game(
        id = id,
        version = version,
        manifest = GameManifest(title = title, guests = guests, capacity = capacity, minPlayers = minPlayers),
        creator = "studio",
        creatorProfile = GameCreator("53"),
    )

    private fun entry(
        room: Room,
        game: String = "reef",
        version: Int = 1,
    ) = RoomEntry(game, version, room)

    @Test
    fun seatsThatAreFreeComeFirst() {
        val locked = room("locked", playing = 3).copy(locked = true)
        val full = room("full", playing = 4)
        val asks = room("asks", playing = 3).copy(requiresApproval = true)
        val rooms = listOf(locked, full, asks, room("quiet", 1), room("busy", 3)).map { entry(it) }
        assertEquals(listOf("busy", "quiet", "asks", "full", "locked"), RoomEntry.arranged(rooms).map { it.id })
    }

    @Test
    fun noCardMovesUnderAFinger() {
        val games = listOf(game())
        val feed = RoomFeed().append(games, listOf(entry(room("a", 3)), entry(room("b", 1)), entry(room("old"), version = 9)))
        assertEquals(listOf("a", "b"), feed.items.map { it.id })
        val next = feed.update(listOf(entry(room("b", 3)), entry(room("new", 2))), games)
        // The closed room left, the other one changed in place, and the new one waits.
        assertEquals(listOf("b" to 3), next.items.map { it.id to it.room.playing })
        assertEquals(listOf("new"), next.arrivals.map { it.id })
        assertEquals(listOf("new", "b"), next.showArrivals().items.map { it.id })
        assertTrue(next.showArrivals().arrivals.isEmpty())
    }

    @Test
    fun anAnswerAboutOneGameLeavesTheOthers() {
        val feed =
            RoomFeed()
                .append(listOf(game()), listOf(entry(room("a"))))
                .append(listOf(game("kart")), listOf(entry(room("k"), "kart")))
        assertEquals(listOf("k"), feed.update(emptyList(), listOf(game())).items.map { it.id })
    }

    @Test
    fun theFilterReadsBothTitles() {
        val item = RoomItem(game(title = "Reef Relay"), room("a").copy(name = "Night swim"))
        assertTrue(RoomFilter(text = " night ").matches(item, "en"))
        assertTrue(RoomFilter(text = "relay").matches(item, "en"))
        assertFalse(RoomFilter(text = "kart").matches(item, "en"))
        assertFalse(RoomFilter(openSeats = true).matches(item.copy(room = room("a", playing = 4)), "en"))
        assertFalse(RoomFilter(guests = true).matches(item.copy(game = game(guests = false)), "en"))
    }

    @Test
    fun theOwnSeatWins() {
        fun action(
            details: RoomDetails?,
            isInside: Boolean = false,
            isMember: Boolean = true,
        ) = RoomAction.of(details, gameAllowsGuests = true, isMember, isInside, now)
        val room = room("a")
        assertEquals(RoomAction.Gone, action(null))
        assertEquals(RoomAction.Back, action(null, isInside = true))
        assertEquals(RoomAction.StartHosting, action(RoomDetails(room, claimsSeat = true)))
        assertEquals(RoomAction.ReturnToSeat, action(RoomDetails(room, claimsSeat = true, hostReturnAt = now + 9.seconds)))
        assertEquals(RoomAction.HostAway(now + 9.seconds), action(RoomDetails(room, hostReturnAt = now + 9.seconds)))
        assertEquals(RoomAction.Join(asGuest = false), action(RoomDetails(room, hostReturnAt = now - 9.seconds)))
        assertEquals(RoomAction.Request, action(RoomDetails(room.copy(requiresApproval = true))))
        assertEquals(RoomAction.Join(asGuest = true), action(RoomDetails(room), isMember = false))
        assertEquals(RoomAction.SignIn, action(RoomDetails(room.copy(allowGuests = false)), isMember = false))
    }

    @Test
    fun aNewRoomFitsItsGame() {
        val form = NewRoomForm.of(game(capacity = 4, minPlayers = 3))
        assertEquals(3..4, form.seatRange)
        assertEquals("Reef", form.name)
        assertFalse(form.copy(name = " ").isReady)
        val coded = form.copy(visibility = NewRoomForm.Visibility.Code)
        assertFalse(coded.isReady)
        assertTrue(coded.copy(code = "abcd").isReady)
        assertFalse(coded.copy(code = "a b c d").isReady)
        val options = coded.copy(code = " abcd ").options(voiceIncluded = null)
        assertEquals("abcd", options.code)
        assertFalse(options.listed)
        assertNull(options.voice)
        assertNull(form.copy(code = "abcd").options(voiceIncluded = true).code)
        assertEquals(true, form.options(voiceIncluded = true).voice)
    }

    @Test
    fun aHiddenHostCanHaveAName() {
        val form = NewRoomForm.of(game()).copy(nickname = " Sun  fish ")
        assertNull(form.options(voiceIncluded = null).guestName)
        assertEquals("Sun fish", form.copy(anonymous = true).options(voiceIncluded = null).guestName)
        assertFalse(form.copy(anonymous = true, nickname = "@sam").isReady)
        assertTrue(form.copy(anonymous = true, nickname = " ").isReady)
    }

    @Test
    fun anotherGameKeepsTheChoices() {
        val form = NewRoomForm.of(game()).copy(approval = true, visibility = NewRoomForm.Visibility.Listed)
        val moved = form.movedTo(game("kart", title = "Kart", capacity = 2))
        assertEquals("Kart", moved.name)
        assertTrue(moved.approval)
        assertEquals(NewRoomForm.Visibility.Listed, moved.visibility)
        assertEquals(2, moved.seats)
        assertEquals("Mine", form.copy(name = "Mine").movedTo(game("kart")).name)
    }

    @Test
    fun anAnswerLastsForTheDayOfItsPost() {
        val note = AnsweredInvite.of(InviteSource.Message("1"), "reef", "Reef", now, postedAt = now - 20.hours)
        assertEquals(now + 4.hours, note.ends)
        // A clock that is behind does not make it longer.
        assertEquals(now + 24.hours, AnsweredInvite.of(InviteSource.Message("1"), "reef", "Reef", now, postedAt = now + 5.hours).ends)
    }

    @Test
    fun onlyAHiddenSeatHasANameOfItsOwn() {
        val join = RoomAction.Join(asGuest = false)
        assertTrue(join.asksForNickname(isHidden = true, reservesHiddenSeat = false))
        assertFalse(join.asksForNickname(isHidden = false, reservesHiddenSeat = true))
        assertTrue(RoomAction.StartHosting.asksForNickname(isHidden = false, reservesHiddenSeat = true))
        assertFalse(RoomAction.StartHosting.asksForNickname(isHidden = true, reservesHiddenSeat = false))
        assertFalse(RoomAction.ReturnToSeat.asksForNickname(isHidden = true, reservesHiddenSeat = true))
    }
}
