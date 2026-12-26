package me.onvo.domain.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import me.onvo.domain.games.GameCardState.Action
import me.onvo.domain.games.GameCardState.Label
import me.onvo.domain.games.GameCardState.Place
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomInvite

class GameCardStateTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val id = "000045a4212cf8547bce"
    private val room = Room(id, "Room", capacity = 4, occupied = 2, playing = 2)
    private val post = Place.Post(now - 1.hours)
    private val invite = RoomInvite(interested = false, count = 3, owner = false, available = true)

    private fun ref(kind: GameShareKind) = GameRef("reef", kind, version = 3, room = id.takeIf { kind == GameShareKind.Room })

    private fun card(
        kind: GameShareKind,
        place: Place = post,
        signedIn: Boolean = true,
        version: Int = 3,
        guests: Boolean = true,
        pasted: Boolean = false,
        invite: Lookup<RoomInvite> = Lookup.Ready(this.invite),
        room: Lookup<Room> = Lookup.Ready(this.room),
        currentRoom: String? = null,
    ): Pair<Label, Action> = GameCardState
        .resolve(ref(kind), place, signedIn, Lookup.Ready(GameCardState.Release(version, guests)), pasted, invite, room, currentRoom, now)
        .let { it.label to it.action }

    @Test
    fun aPlainGameIsPlayed() {
        assertEquals(Label.None to Action.Play, card(GameShareKind.Game))
        assertEquals(Label.None to Action.SignIn, card(GameShareKind.Game, signedIn = false, guests = false))
        assertEquals(Label.None to Action.None, card(GameShareKind.Game, place = Place.Draft))
    }

    @Test
    fun aMissingGameAndALostConnectionAreTwoThings() {
        val gone = GameCardState.resolve(ref(GameShareKind.Room), post, true, Lookup.Missing, now = now)
        assertEquals(Label.Unavailable to Action.None, gone.label to gone.action)
        val failed = GameCardState.resolve(ref(GameShareKind.Room), post, true, Lookup.Failed, now = now)
        assertEquals(Action.Retry, failed.action)
    }

    @Test
    fun anInvitationCollectsInterestAndEnds() {
        assertEquals(Label.PlayInvite to Action.Interest(isOn = false, count = 3), card(GameShareKind.Invite))
        assertEquals(Label.InviteEnded to Action.View, card(GameShareKind.Invite, version = 4))
        assertEquals(Label.InviteEnded to Action.View, card(GameShareKind.Invite, place = Place.Post(now - 24.hours)))
        assertEquals(Label.InviteEnded to Action.View, card(GameShareKind.Invite, invite = Lookup.Missing))
        val owner = Lookup.Ready(invite.copy(owner = true))
        assertEquals(Label.PlayInvite to Action.Manage(3, hasRoom = false), card(GameShareKind.Invite, invite = owner))
    }

    @Test
    fun anOpenedRoomIsJoined() {
        val opened = Lookup.Ready(invite.copy(roomId = id))
        val join = Action.Join(id, isGuest = false, needsApproval = false)
        assertEquals(Label.RoomInvite to join, card(GameShareKind.Invite, invite = opened))
        assertEquals(Label.RoomInvite to Action.Back, card(GameShareKind.Invite, invite = opened, currentRoom = id))
        val asks = Lookup.Ready(room.copy(requiresApproval = true))
        assertEquals(join.copy(needsApproval = true), card(GameShareKind.Room, invite = opened, room = asks).second)
    }

    @Test
    fun theRoomListTellsWhyNobodyCanEnter() {
        val closed = Lookup.Ready(invite.copy(available = false))
        assertEquals(Action.Full, card(GameShareKind.Room, invite = closed, room = Lookup.Ready(room.copy(occupied = 4))).second)
        assertEquals(Action.Locked, card(GameShareKind.Room, invite = closed, room = Lookup.Ready(room.copy(locked = true))).second)
        assertEquals(Label.RoomEnded to Action.View, card(GameShareKind.Room, invite = closed, room = Lookup.Missing))
    }

    @Test
    fun aMessageHasNoInvitationToAsk() {
        assertEquals(Label.PlayInvite to Action.Play, card(GameShareKind.Invite, place = Place.Message))
        assertEquals(Label.PlayInvite to Action.View, card(GameShareKind.Invite, place = Place.Reply))
        val join = Action.Join(id, isGuest = false, needsApproval = false)
        assertEquals(Label.RoomInvite to join, card(GameShareKind.Room, place = Place.Message))
    }

    @Test
    fun guestsJoinWhereTheyAreAllowed() {
        assertEquals(Action.Join(id, isGuest = true, needsApproval = false), card(GameShareKind.Room, signedIn = false).second)
        val members = Lookup.Ready(room.copy(allowGuests = false))
        assertEquals(Action.SignIn, card(GameShareKind.Room, signedIn = false, room = members).second)
        assertEquals(Action.SignIn, card(GameShareKind.Room, signedIn = false, guests = false).second)
    }

    @Test
    fun aPastedRoomThatIsNotListedMayBePrivate() {
        assertEquals(Label.RoomInvite to Action.ViewRoom, card(GameShareKind.Room, pasted = true, version = 9, room = Lookup.Missing))
        assertEquals(Label.RoomEnded to Action.View, card(GameShareKind.Room, place = Place.Message, room = Lookup.Missing))
    }
}
