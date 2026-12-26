package me.onvo.domain.games

import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomGate
import me.onvo.domain.rooms.RoomInvite

/**
 * What a shared game card says and offers. One pure rule for posts, stories, chats and the
 * composer, so the same invitation never disagrees with itself in two places.
 */
data class GameCardState(
    val label: Label,
    val action: Action,
) {
    enum class Label { None, PlayInvite, RoomInvite, InviteEnded, RoomEnded, Unavailable }

    sealed interface Action {
        data object None : Action

        data object Loading : Action

        data object Retry : Action

        data object Play : Action

        data object View : Action

        data object SignIn : Action

        data class Join(
            val room: String,
            val isGuest: Boolean,
            val needsApproval: Boolean,
        ) : Action

        /** Opens the room preview, which can ask about a private room. */
        data object ViewRoom : Action

        /** This device already sits in the room. */
        data object Back : Action

        data object Locked : Action

        data object Full : Action

        data class Interest(
            val isOn: Boolean,
            val count: Int,
        ) : Action

        data class Manage(
            val count: Int,
            val hasRoom: Boolean,
        ) : Action
    }

    /** Where the card is. Only the root of a post and a story can hold an invitation. */
    sealed interface Place {
        data class Post(
            val createdAt: Instant,
        ) : Place

        data object Story : Place

        /** A reply or a quoted post. */
        data object Reply : Place

        /** A direct or group message. */
        data object Message : Place

        /** The preview inside a composer. */
        data object Draft : Place
    }

    /** The facts of the live game a card needs. */
    data class Release(
        val version: Int,
        val guests: Boolean,
    ) {
        constructor(game: Game) : this(game.version, game.allowsGuests)
    }

    companion object {
        /**
         * @param invite is read for [Place.Post] and [Place.Story] when signed in.
         * @param room the entry of the game's public list with the card's room ID:
         * [Lookup.Missing] once the list no longer has it.
         * @param pasted marks a link found in plain text: it names no release, it holds no
         * invitation, and a room the public list does not have may simply be private.
         */
        fun resolve(
            ref: GameRef,
            place: Place,
            signedIn: Boolean,
            game: Lookup<Release>,
            pasted: Boolean = false,
            invite: Lookup<RoomInvite> = Lookup.Missing,
            room: Lookup<Room> = Lookup.Missing,
            currentRoom: String? = null,
            now: Instant = Clock.System.now(),
        ): GameCardState {
            val invited =
                when (ref.kind) {
                    GameShareKind.Game -> Label.None
                    GameShareKind.Invite -> Label.PlayInvite
                    GameShareKind.Room -> Label.RoomInvite
                }
            val release =
                when (game) {
                    Lookup.Loading -> return GameCardState(invited, Action.Loading)
                    Lookup.Failed -> return GameCardState(Label.Unavailable, Action.Retry)
                    Lookup.Missing -> return GameCardState(Label.Unavailable, Action.None)
                    is Lookup.Ready -> game.value
                }
            val play = if (signedIn || release.guests) Action.Play else Action.SignIn
            if (ref.kind == GameShareKind.Game) {
                return GameCardState(Label.None, if (place == Place.Draft) Action.None else play)
            }

            // An invitation belongs to one exact release and, in a post, to one day.
            if (!pasted) {
                val isOver = place is Place.Post && now >= place.createdAt + RoomInvite.LIFETIME
                if (release.version != ref.version || isOver) return GameCardState(Label.InviteEnded, Action.View)
            }
            if (place == Place.Draft) return GameCardState(invited, Action.None)

            val hasInvite = signedIn && !pasted && (place is Place.Post || place == Place.Story)
            if (hasInvite) return invitation(ref, invited, invite, room, release, currentRoom)
            return when {
                ref.kind == GameShareKind.Invite -> GameCardState(invited, if (place == Place.Message) play else Action.View)
                pasted && room == Lookup.Missing && ref.room != currentRoom -> GameCardState(Label.RoomInvite, Action.ViewRoom)
                else -> seat(room, ref.room, release, signedIn, currentRoom)
            }
        }

        private fun invitation(
            ref: GameRef,
            invited: Label,
            invite: Lookup<RoomInvite>,
            room: Lookup<Room>,
            release: Release,
            currentRoom: String?,
        ): GameCardState {
            val state =
                when (invite) {
                    Lookup.Loading -> return GameCardState(invited, Action.Loading)
                    Lookup.Failed -> return GameCardState(invited, Action.Retry)
                    // Revoked, expired, removed or hidden from this viewer. The server does not say which.
                    Lookup.Missing -> return GameCardState(Label.InviteEnded, Action.View)
                    is Lookup.Ready -> invite.value
                }
            val isOpened = state.roomId != null || ref.kind == GameShareKind.Room || !state.available
            if (state.owner) {
                val isEnded = isOpened && state.roomId == null && ref.room != null && room == Lookup.Missing
                val label =
                    if (isEnded) {
                        Label.RoomEnded
                    } else if (isOpened) {
                        Label.RoomInvite
                    } else {
                        invited
                    }
                return GameCardState(label, Action.Manage(state.count, isOpened))
            }
            if (state.roomId != null) {
                if (state.roomId == currentRoom) return GameCardState(Label.RoomInvite, Action.Back)
                val needsApproval = room.value?.takeIf { it.id == state.roomId }?.requiresApproval == true
                return GameCardState(Label.RoomInvite, Action.Join(state.roomId, isGuest = false, needsApproval = needsApproval))
            }
            if (state.available) return GameCardState(Label.PlayInvite, Action.Interest(state.interested, state.count))
            // Not available: locked, full or gone. The room list tells which, when the card has the ID.
            if (ref.room == null) return GameCardState(Label.RoomInvite, Action.View)
            // The list is read more often, so a seat that opened again wins over the older answer.
            val detail = seat(room, ref.room, release, signedIn = true, currentRoom = currentRoom)
            return if (detail.action == Action.Retry) GameCardState(Label.RoomInvite, Action.View) else detail
        }

        private fun seat(
            room: Lookup<Room>,
            id: String?,
            release: Release,
            signedIn: Boolean,
            currentRoom: String?,
        ): GameCardState {
            if (id != null && id == currentRoom) return GameCardState(Label.RoomInvite, Action.Back)
            val live =
                when (room) {
                    Lookup.Loading -> return GameCardState(Label.RoomInvite, Action.Loading)
                    Lookup.Failed -> return GameCardState(Label.RoomInvite, Action.Retry)
                    Lookup.Missing -> return GameCardState(Label.RoomEnded, Action.View)
                    is Lookup.Ready -> room.value
                }
            val action =
                when (val gate = RoomGate.resolve(live, release.guests, signedIn)) {
                    RoomGate.Gone -> Action.View
                    RoomGate.Locked -> Action.Locked
                    RoomGate.Full -> Action.Full
                    RoomGate.SignIn -> Action.SignIn
                    is RoomGate.Join -> Action.Join(live.id, gate.asGuest, gate.approval)
                }
            return GameCardState(Label.RoomInvite, action)
        }
    }
}
