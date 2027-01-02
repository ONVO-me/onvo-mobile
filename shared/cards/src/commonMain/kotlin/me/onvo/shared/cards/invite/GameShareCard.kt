package me.onvo.shared.cards.invite

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.core.text.Strings
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCardState
import me.onvo.domain.games.GameCardState.Action
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.Lookup
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.people.Author
import me.onvo.domain.play.openLink
import me.onvo.domain.play.play
import me.onvo.domain.rooms.AnsweredInvite
import me.onvo.domain.rooms.InviteAnswer
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.session.isMember
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.CardServices
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameWords

enum class ShareCardSize {
    /** In a chat, up to 280 dp wide. */
    Bubble,

    /** In a feed, a thread or a composer, up to 480 dp wide. */
    Post,

    /** The panel over the art of a story. */
    Story,
}

/**
 * A shared game, an invitation or a room, wherever it appears: with its live state and the one
 * thing to do about it. It asks for news only while it is on screen and the app is in front.
 *
 *     GameShareCard(ref, source = InviteSource.Message(post.id), createdAt = post.createdAt, author = post.author)
 *     GameShareCard(ref)                                      // a reply or a quoted post
 *     GameShareCard(ref, size = ShareCardSize.Bubble)         // a chat
 *     GameShareCard(ref, source = InviteSource.Story(id), size = ShareCardSize.Story, author = story.author)
 *     GameShareCard(ref, onRemove = { … })                    // a composer
 *
 * @param source the post or story that holds the invitation. Null in chats, replies and quotes.
 * @param createdAt when the post was made. Its invitation ends a day later.
 * @param author who invites, for the message that their room is open.
 * @param onRemove turns the card into the preview of a composer, with a button to take it off.
 * @param onSheet tells whether a sheet of the card lies over the screen, for a story that waits meanwhile.
 */
@Composable
fun GameShareCard(
    ref: GameRef,
    modifier: Modifier = Modifier,
    source: InviteSource? = null,
    size: ShareCardSize = ShareCardSize.Post,
    createdAt: Instant? = null,
    author: Author? = null,
    onRemove: (() -> Unit)? = null,
    onSheet: (Boolean) -> Unit = {},
) {
    val place =
        when {
            onRemove != null -> GameCardState.Place.Draft
            source is InviteSource.Story -> GameCardState.Place.Story
            source is InviteSource.Message -> GameCardState.Place.Post(createdAt ?: Instant.DISTANT_FUTURE)
            size == ShareCardSize.Bubble -> GameCardState.Place.Message
            else -> GameCardState.Place.Reply
        }
    val services = cardServices()
    if (services == null) {
        // A picture of a screen, without an app behind it.
        val facts = ShareCardFacts.of(ref, place, isMember = true, game = Lookup.Ready(ref.standIn()))
        return ShareCardContent(facts, size, {}, {}, {}, {}, {}, modifier, onRemove)
    }
    val watch = remember(services, ref, place, source) { ShareCardWatch(services, ref, place, source) }
    val live by remember(watch) { watch.facts() }.collectAsStateWithLifecycle(remember(watch) { watch.first() })
    var isManaging by rememberSaveable(source) { mutableStateOf(false) }
    val taps = rememberShareCardTaps(services, watch, source, createdAt, author) { isManaging = true }
    // Between two cards in a recycled row the last value still belongs to the one before.
    val facts = if (live.ref.id == ref.id && live.place == place) live else watch.first()
    ShareCardContent(
        facts,
        size,
        onAction = { taps.perform(it, facts) },
        onOpen = { taps.open(facts) },
        onOpenCreator = { taps.openCreator(facts) },
        onRetry = taps::retry,
        onOpenAddress = taps::openAddress,
        modifier,
        onRemove,
    )
    if (isManaging && source != null) {
        val tell by rememberUpdatedState(onSheet)
        DisposableEffect(Unit) {
            tell(true)
            // The card can go while its sheet is open, and then nothing else would say so.
            onDispose { tell(false) }
        }
        ManageInviteSheet(facts.ref, facts.gameTitle, source, onDismiss = { isManaging = false })
    }
}

/** The card without anything live behind it. Pictures and previews draw every state with it. */
@Composable
internal fun ShareCardContent(
    facts: ShareCardFacts,
    size: ShareCardSize,
    onAction: (Action) -> Unit,
    onOpen: () -> Unit,
    onOpenCreator: () -> Unit,
    onRetry: () -> Unit,
    onOpenAddress: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
) {
    val isCompact = size == ShareCardSize.Bubble
    Box(modifier) {
        when {
            size == ShareCardSize.Story -> StoryInvitePanel(facts, onAction, onOpen, onOpenCreator)
            facts.isUnknown -> UnreadShareCard(facts, isCompact, onRetry, onOpenAddress)
            else -> ShareCardBody(facts, isCompact, onAction, onOpen)
        }
        if (onRemove != null) {
            IconButton(
                OnvoIcon.Close,
                tr("replyModal.removeMedia"),
                onRemove,
                Modifier.align(Alignment.TopEnd).padding(4.dp),
                IconButtonSurface.GlassClear,
            )
        }
    }
}

@Composable
private fun rememberShareCardTaps(
    services: CardServices,
    watch: ShareCardWatch,
    source: InviteSource?,
    createdAt: Instant?,
    author: Author?,
    onManage: () -> Unit,
): ShareCardTaps {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val language = LocalLanguage.current
    val manage by rememberUpdatedState(onManage)
    return remember(services, watch, navigator, toasts, author, language) {
        ShareCardTaps(services, watch, source, createdAt, author, navigator, toasts, haptics, scope, language) { manage() }
    }
}

private class ShareCardTaps(
    private val services: CardServices,
    private val watch: ShareCardWatch,
    private val source: InviteSource?,
    private val createdAt: Instant?,
    private val author: Author?,
    private val navigator: Navigator,
    private val toasts: ToastCenter,
    private val haptics: Haptics,
    private val scope: CoroutineScope,
    private val language: String,
    private val manage: () -> Unit,
) {
    fun open(facts: ShareCardFacts) = navigator.open(Route.Game(facts.ref.id))

    fun openCreator(facts: ShareCardFacts) {
        facts.creator?.let { navigator.open(Route.Profile(it)) }
    }

    fun openAddress(address: String) = navigator.openUrl(address)

    fun retry() {
        scope.launch { watch.retry() }
    }

    fun perform(
        action: Action,
        facts: ShareCardFacts,
    ) {
        when (action) {
            Action.None, Action.Loading, Action.Locked, Action.Full -> Unit
            Action.Retry -> retry()
            Action.Play -> play(facts)
            Action.View -> open(facts)
            Action.SignIn -> {
                val isGame = facts.ref.kind == GameShareKind.Game
                navigator.asMember(if (isGame) SignInReason.General else SignInReason.Join) { if (isGame) play(facts) }
            }
            is Action.Join -> preview(action.room, facts)
            Action.ViewRoom -> facts.ref.room?.let { preview(it, facts) }
            Action.Back -> {
                navigator.dismiss()
                services.play.expand()
            }
            is Action.Interest -> answer(!action.isOn, facts)
            is Action.Manage -> manage()
        }
    }

    private fun play(facts: ShareCardFacts) {
        val game = facts.game ?: return open(facts)
        val linkId = facts.ref.link
        if (linkId != null) {
            val openLink = {
                navigator.dismiss()
                services.play.openLink(PersonalLinkSpot(game.id, linkId))
            }
            if (services.session.isMember || game.allowsGuests) {
                openLink()
            } else {
                navigator.asMember(SignInReason.General) { services.play.openLink(PersonalLinkSpot(game.id, linkId)) }
            }
            return
        }
        if (services.session.isMember || game.allowsGuests) {
            // The player lies below the sheets, so a sheet would hide the game.
            navigator.dismiss()
            services.play.play(game.id)
        } else {
            navigator.asMember(SignInReason.General) { services.play.play(game.id) }
        }
    }

    /** Never straight into a room: the preview says what it is, and asks for a code. */
    private fun preview(
        room: String,
        facts: ShareCardFacts,
    ) = navigator.present(Sheet.RoomPreview(facts.ref.id, room))

    private fun answer(
        isOn: Boolean,
        facts: ShareCardFacts,
    ) {
        val source = source ?: return
        if (isOn) haptics.success() else haptics.select()
        val note =
            AnsweredInvite.of(
                source = source,
                game = facts.ref.id,
                title = facts.game?.let { GameWords.title(it, language) } ?: facts.ref.title.orEmpty(),
                now = Clock.System.now(),
                host = author?.let { AnsweredInvite.Host(it.name, it.avatarUrl) },
                postedAt = createdAt,
            )
        scope.launch {
            val answer = services.invites.setInterested(source, isOn, note)
            if (answer != InviteAnswer.Accepted) toasts.error(Strings.text("invite.reply.failed"))
        }
    }
}

/** The game as far as the card itself describes it. */
private fun GameRef.standIn(): Game = Game(
    id = id,
    version = version ?: 1,
    manifest = GameManifest(title = title.orEmpty(), images = listOfNotNull(image).toImmutableList()),
    creator = creator.orEmpty(),
    creatorProfile = GameCreator(id = ""),
)
