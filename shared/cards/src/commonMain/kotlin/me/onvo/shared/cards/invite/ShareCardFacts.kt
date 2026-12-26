package me.onvo.shared.cards.invite

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCardState
import me.onvo.domain.games.GameCardState.Label
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.Lookup
import me.onvo.domain.games.map
import me.onvo.domain.games.value
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomInvite
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.rooms.RoomWords

/** Everything one card shows at this moment. */
@Immutable
data class ShareCardFacts(
    val ref: GameRef,
    val place: GameCardState.Place,
    val state: GameCardState,
    val game: Game? = null,
    val room: Room? = null,
    /** The first answer of this login explains on its card what happens next. */
    val waits: Boolean = false,
    val isMember: Boolean = true,
) {
    /** Neither the message nor the server could say yet which game this is. */
    val isUnknown: Boolean get() = game == null && ref.title == null

    val isMessage: Boolean get() = place == GameCardState.Place.Message

    /** Something can still happen here, so its label may shine. */
    val isOpen: Boolean get() = state.label == Label.PlayInvite || state.label == Label.RoomInvite

    val creator: String? get() = (game?.creator ?: ref.creator)?.ifEmpty { null }

    /** The picture that was shared, from the live game as soon as it is there. */
    val art: String? get() = if (game == null) ref.image else game.images.getOrNull(ref.shot) ?: game.cover ?: ref.image

    companion object {
        fun of(
            ref: GameRef,
            place: GameCardState.Place,
            isMember: Boolean,
            game: Lookup<Game>,
            invite: Lookup<RoomInvite> = Lookup.Missing,
            room: Lookup<Room> = Lookup.Missing,
            currentRoom: String? = null,
            waits: Boolean = false,
            now: Instant = Clock.System.now(),
        ): ShareCardFacts = ShareCardFacts(
            ref = ref,
            place = place,
            state =
                GameCardState.resolve(
                    ref = ref,
                    place = place,
                    signedIn = isMember,
                    game = release(ref, game),
                    pasted = ref.version == null,
                    invite = invite,
                    room = room,
                    currentRoom = currentRoom,
                    now = now,
                ),
            game = game.value,
            room = room.value,
            waits = waits,
            isMember = isMember,
        )

        /** The invitation to read for a card. Only posts and stories have one, and only members may ask. */
        fun asksFor(
            ref: GameRef,
            place: GameCardState.Place,
            source: InviteSource?,
            isMember: Boolean,
        ): InviteSource? = when {
            !isMember || ref.kind == GameShareKind.Game || ref.version == null -> null
            place is GameCardState.Place.Post || place == GameCardState.Place.Story -> source
            else -> null
        }

        /**
         * Without a network the game can be a copy from before the card was made. It knows nothing
         * about the card and must not call it outdated.
         */
        private fun release(
            ref: GameRef,
            game: Lookup<Game>,
        ): Lookup<GameCardState.Release> {
            val made = ref.version
            val isOlder = ref.kind != GameShareKind.Game && made != null && game.value?.let { it.version < made } == true
            return if (isOlder) Lookup.Failed else game.map { GameCardState.Release(it) }
        }
    }
}

/** The line above the title of a card. */
@Immutable
internal data class ShareCardStatus(
    val text: String,
    val icon: OnvoIcon,
)

internal val ShareCardFacts.gameTitle: String
    @Composable @ReadOnlyComposable
    get() = game?.let { GameWords.title(it) } ?: ref.title.orEmpty()

/** A chat is about the room, a post about the game. */
internal val ShareCardFacts.title: String
    @Composable @ReadOnlyComposable
    get() = room?.name?.takeIf { isMessage && it.isNotBlank() } ?: gameTitle

internal val ShareCardFacts.detail: String?
    @Composable @ReadOnlyComposable
    get() = if (isMessage && room != null) GameWords.line(gameTitle, RoomWords.seats(room)) else creator?.let(GameWords::handle)

/** The seats stand next to the label where the title does not have them already. */
internal val ShareCardFacts.status: ShareCardStatus?
    @Composable @ReadOnlyComposable
    get() =
        when (state.label) {
            Label.None -> null
            Label.PlayInvite -> ShareCardStatus(tr("invite.as.play"), OnvoIcon.PersonPlus)
            Label.RoomInvite -> {
                val seats = room?.takeUnless { isMessage }?.let(RoomWords::seats)
                ShareCardStatus(GameWords.line(tr("invite.as.room"), seats), OnvoIcon.People)
            }
            Label.InviteEnded -> ShareCardStatus(tr("invite.card.ended"), OnvoIcon.Clock)
            Label.RoomEnded -> ShareCardStatus(tr("invite.card.roomEnded"), OnvoIcon.Clock)
            Label.Unavailable -> ShareCardStatus(tr("invite.card.missing"), OnvoIcon.Alert)
        }
