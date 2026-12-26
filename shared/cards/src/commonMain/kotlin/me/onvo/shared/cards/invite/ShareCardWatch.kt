package me.onvo.shared.cards.invite

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.state.LoadState
import me.onvo.domain.games.GameCardState
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.Lookup
import me.onvo.domain.games.value
import me.onvo.domain.play.PlayStage
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomInvite
import me.onvo.domain.session.isMember
import me.onvo.domain.session.member
import me.onvo.shared.cards.CardServices

/**
 * Puts a card together from the live game, the invitation and its room. Nothing is asked for until
 * [facts] is collected, so a card costs nothing while it is off screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ShareCardWatch(
    private val services: CardServices,
    private val ref: GameRef,
    private val place: GameCardState.Place,
    private val source: InviteSource?,
) {
    /** What is known before any answer, for the first frame. */
    fun first(): ShareCardFacts {
        val card = services.invites.current(ref, source)
        val isMember = services.session.isMember
        val game = services.games.peek(card.id)
        val room = card.room?.let { id -> services.rooms.peek(card.id)?.firstOrNull { it.id == id } }
        return ShareCardFacts.of(
            ref = card,
            place = place,
            isMember = isMember,
            game = game?.let { Lookup.Ready(it) } ?: Lookup.Loading,
            invite = if (asks(card, isMember) == null) Lookup.Missing else Lookup.Loading,
            room = if (card.room == null) Lookup.Missing else room?.let { Lookup.Ready(it) } ?: Lookup.Loading,
            currentRoom =
                services.play.nowPlaying.value
                    ?.roomId,
        )
    }

    /** Rests while a game in front hides everything below it. */
    fun facts(): Flow<ShareCardFacts> =
        services.play.stage.map { it == PlayStage.FullScreen }.distinctUntilChanged().flatMapLatest { isHidden ->
            if (isHidden) emptyFlow() else live()
        }

    suspend fun retry() = coroutineScope {
        val card = services.invites.current(ref, source)
        launch { services.games.load(card.id) }
        launch { asks(card, services.session.isMember)?.let { services.invites.refresh(it) } }
        if (card.room != null) services.rooms.refresh(card.id)
    }

    private fun live(): Flow<ShareCardFacts> {
        val card =
            services.invites.changes
                .map { services.invites.current(ref, source) }
                .distinctUntilChanged()
        val isMember =
            services.session.state
                .map { it.member != null }
                .distinctUntilChanged()
        return combine(card, isMember, ::Pair)
            .distinctUntilChanged()
            .flatMapLatest { (card, isMember) -> live(card, isMember) }
            .distinctUntilChanged()
    }

    private fun live(
        card: GameRef,
        isMember: Boolean,
    ): Flow<ShareCardFacts> {
        val games = services.games
        val game = games.card(card.id).map { it.lookup() }
        val asked = asks(card, isMember)
        val invite: Flow<Lookup<RoomInvite>> =
            asked?.let { services.invites.live(it).map { state -> state.lookup() } } ?: flowOf(Lookup.Missing)
        val room =
            invite.map { it.value?.roomId ?: card.room }.distinctUntilChanged().flatMapLatest { id ->
                // A plain game has no room, and nothing about it changes under the reader.
                if (id == null || card.kind == GameShareKind.Game) flowOf(Lookup.Missing) else room(card.id, id)
            }
        val current =
            services.play.nowPlaying
                .map { it?.roomId }
                .distinctUntilChanged()
        val waits =
            services.invites.firstAnswer
                .map { it != null && it == source }
                .distinctUntilChanged()
        return combine(combine(game, invite, room, ::Triple), current, waits, clock(card)) { (game, invite, room), current, waits, now ->
            ShareCardFacts.of(card, place, isMember, game, invite, room, current, waits, now)
        }
    }

    private fun room(
        game: String,
        id: String,
    ): Flow<Lookup<Room>> = services.rooms.liveRoom(game, id).map { it.lookup() }

    private fun asks(
        card: GameRef,
        isMember: Boolean,
    ) = ShareCardFacts.asksFor(card, place, source, isMember)

    /** An invitation in a post ends by itself after a day. */
    private fun clock(card: GameRef) = flow {
        emit(Clock.System.now())
        while (card.kind != GameShareKind.Game && place is GameCardState.Place.Post) {
            delay(30.seconds)
            emit(Clock.System.now())
        }
    }
}

/** The same in the words of [GameCardState], where "not found" is an answer. */
internal fun <T> LoadState<T>.lookup(): Lookup<T> = when (this) {
    LoadState.Idle, LoadState.Loading -> Lookup.Loading
    is LoadState.Loaded -> Lookup.Ready(content)
    is LoadState.Failed -> if (problem.isNotFound) Lookup.Missing else Lookup.Failed
}
