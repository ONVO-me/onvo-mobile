package me.onvo.shared.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.rooms.InvitesRepository
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.platform.network.NetworkStatus
import me.onvo.platform.system.Clipboard
import me.onvo.shared.cards.invite.RoomErrands
import org.koin.mp.KoinPlatform

/** Everything the cards of games and rooms read and change. One for the whole app. */
@Stable
class CardServices(
    val session: SessionStore,
    val games: GamesRepository,
    val library: LibraryRepository,
    val rooms: RoomsRepository,
    val invites: InvitesRepository,
    val play: PlayCenter,
    val chats: ChatsRepository,
    val people: PeopleRepository,
    val follows: FollowsRepository,
    val errands: RoomErrands,
    val network: NetworkStatus,
    val clipboard: Clipboard,
    /** Lives as long as the app and runs on the main thread: a message goes out when its sheet is long closed. */
    val scope: CoroutineScope,
)

/** Replaces the services of the app, for tests and pictures. */
val LocalCardServices = staticCompositionLocalOf<CardServices?> { null }

/** Null in a picture of a screen, where no app is running. Cards show what they were given then. */
@Composable
internal fun cardServices(): CardServices? = LocalCardServices.current ?: KoinPlatform.getKoinOrNull()?.getOrNull<CardServices>()
