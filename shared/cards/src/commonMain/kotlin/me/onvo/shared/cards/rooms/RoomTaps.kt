package me.onvo.shared.cards.rooms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.ToastCenter
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import me.onvo.shared.cards.CardServices
import me.onvo.shared.cards.cardServices

/** What a tap on a room does, wherever the room is drawn. */
@Stable
interface RoomTaps {
    val isMember: Boolean

    fun isInside(item: RoomItem): Boolean

    /** What the button of its card says. */
    fun action(item: RoomItem): RoomAction

    /** The preview of the room. The own one needs no second look, so it opens the player. */
    fun open(item: RoomItem)

    fun openGame(item: RoomItem)

    fun invite(item: RoomItem)

    fun copyLink(item: RoomItem)
}

/** Pictures and tests can put their own here. */
val LocalRoomTaps = staticCompositionLocalOf<RoomTaps?> { null }

/** Opens the report form of a room. Null where no list offers one. */
val LocalRoomReport = staticCompositionLocalOf<((RoomItem) -> Unit)?> { null }

/** Every room card inside offers a report. The list holds the form, because a room can close while somebody writes. */
@Composable
fun RoomReports(
    onReport: (RoomItem) -> Unit,
    content: @Composable () -> Unit,
) {
    val navigator = LocalNavigator.current
    val report by rememberUpdatedState(onReport)
    val asMember = remember(navigator) { { item: RoomItem -> navigator.asMember(SignInReason.General) { report(item) } } }
    CompositionLocalProvider(LocalRoomReport provides asMember, content = content)
}

@Composable
fun roomTaps(): RoomTaps = LocalRoomTaps.current ?: cardServices()?.let { rememberRoomTaps(it) } ?: StillRoomTaps

@Composable
private fun rememberRoomTaps(services: CardServices): RoomTaps {
    val session = services.session.state.collectAsStateWithLifecycle()
    val now = services.play.nowPlaying.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    return remember(services, navigator, toasts) { LiveRoomTaps(services.play, services.clipboard, navigator, toasts, session, now) }
}

private class LiveRoomTaps(
    private val play: PlayCenter,
    private val clipboard: Clipboard,
    private val navigator: Navigator,
    private val toasts: ToastCenter,
    session: State<SessionState>,
    now: State<NowPlaying?>,
) : RoomTaps {
    private val session by session
    private val now by now

    override val isMember: Boolean get() = session.member != null

    override fun isInside(item: RoomItem): Boolean = now?.roomId == item.id

    override fun action(item: RoomItem): RoomAction = RoomAction.of(item.room, item.game, isMember, isInside(item))

    override fun open(item: RoomItem) = if (isInside(item)) play.expand() else navigator.present(Sheet.RoomPreview(item.game.id, item.id))

    override fun openGame(item: RoomItem) = navigator.open(Route.Game(item.game.id))

    override fun invite(item: RoomItem) = navigator.present(Sheet.ShareGame(item.game.id, ShareRoom(item.id, item.room.name)))

    override fun copyLink(item: RoomItem) {
        clipboard.copy(RoomWords.address(item.game.id, item.id))
        toasts.success(Strings.text("share.copied"))
    }
}

/** What a long press on a room offers. */
@Composable
fun roomMenu(
    item: RoomItem,
    taps: RoomTaps = roomTaps(),
): List<MenuEntry> {
    val report = LocalRoomReport.current
    return buildList {
        add(MenuEntry(tr("rooms.gameDetails"), OnvoIcon.Info) { taps.openGame(item) })
        if (taps.isMember && !item.game.isLink) add(MenuEntry(tr("invite.title.room"), OnvoIcon.PersonPlus) { taps.invite(item) })
        add(MenuEntry(tr("share.copyLink"), OnvoIcon.Link) { taps.copyLink(item) })
        if (report != null && !item.game.isLink) {
            add(MenuEntry(tr("games.report.room"), OnvoIcon.Flag, isDestructive = true, startsSection = true) { report(item) })
        }
    }
}

private object StillRoomTaps : RoomTaps {
    override val isMember = true

    override fun isInside(item: RoomItem) = false

    override fun action(item: RoomItem): RoomAction = RoomAction.of(item.room, item.game, isMember = true, isInside = false)

    override fun open(item: RoomItem) = Unit

    override fun openGame(item: RoomItem) = Unit

    override fun invite(item: RoomItem) = Unit

    override fun copyLink(item: RoomItem) = Unit
}
