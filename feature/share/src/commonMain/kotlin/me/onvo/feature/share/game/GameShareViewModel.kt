package me.onvo.feature.share.game

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.state.LoadState
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.SharePlan
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.domain.session.member
import me.onvo.feature.share.game.GameShareIntent.Copy
import me.onvo.feature.share.game.GameShareIntent.CopyCode
import me.onvo.feature.share.game.GameShareIntent.Failed
import me.onvo.feature.share.game.GameShareIntent.More
import me.onvo.feature.share.game.GameShareIntent.OpenRoom
import me.onvo.feature.share.game.GameShareIntent.Post
import me.onvo.feature.share.game.GameShareIntent.Retry
import me.onvo.feature.share.game.GameShareIntent.ShareAs
import me.onvo.feature.share.game.GameShareIntent.Story
import me.onvo.feature.share.game.GameShareIntent.Write
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareKind
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.navigation.StoryDraft
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard

@Immutable
data class GameShareState(
    val game: LoadState<Game> = LoadState.Loading,
    val shared: ShareRoom? = null,
    /** What is known about the room, for the rules. */
    val facts: SharePlan.RoomFacts? = null,
    /** The room as the public list or the own seat shows it. */
    val room: Room? = null,
    /** Only known to the device that opened the room. It never goes into a link or a message. */
    val code: String? = null,
    val isMember: Boolean = false,
    val wantsInvite: Boolean = true,
    /** Null until the person changes it, so that the text can follow what is shared. */
    val written: String? = null,
    val site: String = GameAddress.SITE,
) {
    val plan: SharePlan? = game.value?.let { SharePlan(it.id, it.isMultiplayer, facts, wantsInvite) }
    val address: String? get() = plan?.address(site)
    val roomName: String? get() = shared?.let { room?.name ?: it.name }

    /** The card people get, or null when only the address can be sent. */
    val card: GameRef? get() = plan?.takeIf { it.takesCard }?.let { GameRef(id = it.game, kind = it.kind, room = it.room?.id) }

    /** @param suggested the words that fit [plan], used until the person writes own ones. */
    fun text(suggested: String): String = plan?.text(written ?: suggested, GameLimits.comment, site).orEmpty()
}

sealed interface GameShareIntent {
    data object Retry : GameShareIntent

    data class ShareAs(
        val isInvite: Boolean,
    ) : GameShareIntent

    data class Write(
        val text: String,
    ) : GameShareIntent

    data object Copy : GameShareIntent

    data object CopyCode : GameShareIntent

    /** The share sheet of the system, with [title] and the cover as a PNG in its preview. */
    data class More(
        val title: String,
        val cover: ByteArray?,
    ) : GameShareIntent

    data object Post : GameShareIntent

    data object Story : GameShareIntent

    /** The own room, where its host can make it public. */
    data object OpenRoom : GameShareIntent

    /** A message did not arrive, so the room may have changed. */
    data object Failed : GameShareIntent
}

sealed interface GameShareEffect {
    data class Open(
        val sheet: Sheet,
    ) : GameShareEffect

    data object CodeCopied : GameShareEffect

    data object NothingOpened : GameShareEffect

    data object Leave : GameShareEffect
}

/** What the share sheet of a game or a room is about to send, and how it goes out. */
@OptIn(ExperimentalCoroutinesApi::class)
class GameShareViewModel(
    private val gameId: String,
    private val shared: ShareRoom?,
    private val games: GamesRepository,
    private val rooms: RoomsRepository,
    private val play: PlayCenter,
    session: SessionStore,
    address: PublicAddress,
    private val clipboard: Clipboard,
    private val launcher: ShareLauncher,
) : MviViewModel<GameShareState, GameShareIntent, GameShareEffect>(
        GameShareState(
            game = games.peek(gameId)?.let { LoadState.Loaded(it) } ?: LoadState.Loading,
            shared = shared,
            facts = shared?.let { SharePlan.RoomFacts(it.id) },
            code = shared?.let { rooms.code(it.id) },
            isMember = session.isMember,
            site = address.site,
        ),
    ) {
    init {
        games.card(gameId).onEach { update { copy(game = it) } }.launchIn(viewModelScope)
        session.state.onEach { update { copy(isMember = it.member != null) } }.launchIn(viewModelScope)
        if (shared != null) watch(shared)
    }

    /** Seats go while people read, so the room is asked for as long as the sheet is open. */
    private fun watch(shared: ShareRoom) {
        // In the own room the device knows more than the public list.
        val seat = play.nowPlaying.map { now -> now?.takeIf { it.roomId == shared.id } }.distinctUntilChanged()
        val listed = seat.map { it?.isHost }.distinctUntilChanged().flatMapLatest { rooms.liveRoom(gameId, shared.id) }
        val game = state.map { it.game.value }.distinctUntilChanged()
        val access =
            combine(seat, game, ::Pair).flatMapLatest { (seat, game) ->
                if (seat == null || game == null) flowOf(null) else flowOf(rooms.check(game, shared.id))
            }
        combine(listed, seat, game, access) { room, seat, game, check ->
            val own = (check as? RoomCheck.Found)?.details?.room
            val known = own ?: room.value
            val facts =
                if (known == null) {
                    // A complete list without it means private, or over. Its address works for both.
                    SharePlan.RoomFacts(
                        shared.id,
                        isListed =
                            if (room.error?.isNotFound ==
                                true
                            ) {
                                false
                            } else {
                                null
                            },
                        isMine = seat?.isHost == true,
                    )
                } else {
                    SharePlan.RoomFacts(
                        id = shared.id,
                        isListed = known.listed,
                        isLocked = known.locked,
                        isFull = known.isFull,
                        requiresCode = known.requiresCode,
                        allowsGuests = known.allowGuests && game?.allowsGuests != false,
                        isMine = seat?.isHost == true,
                    )
                }
            known to facts
        }.onEach { (room, facts) -> update { copy(room = room, facts = facts) } }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: GameShareIntent) {
        when (intent) {
            Retry -> viewModelScope.launch { games.load(gameId) }
            is ShareAs -> update { copy(wantsInvite = intent.isInvite) }
            is Write -> update { copy(written = intent.text) }
            Copy -> state.value.address?.let(clipboard::copy)
            CopyCode ->
                state.value.code?.let {
                    clipboard.copy(it)
                    send(GameShareEffect.CodeCopied)
                }
            is More -> more(intent)
            Post -> open { Sheet.Compose(ComposeDraft(gameId = gameId, room = shared, kind = it)) }
            Story -> open { Sheet.ComposeStory(StoryDraft(gameId, shared, it)) }
            OpenRoom -> {
                play.expand()
                send(GameShareEffect.Leave)
            }
            Failed -> if (shared != null) viewModelScope.launch { rooms.refresh(gameId) }
        }
    }

    private fun open(sheet: (ShareKind) -> Sheet) {
        state.value.plan?.let { send(GameShareEffect.Open(sheet(it.kind.asShareKind()))) }
    }

    private fun more(intent: More) {
        val address = state.value.address ?: return
        viewModelScope.launch {
            if (!launcher.share(address, intent.title, intent.cover)) send(GameShareEffect.NothingOpened)
        }
    }

    private fun GameShareKind.asShareKind(): ShareKind = when (this) {
        GameShareKind.Game -> ShareKind.Game
        GameShareKind.Invite -> ShareKind.Invite
        GameShareKind.Room -> ShareKind.Room
    }
}
