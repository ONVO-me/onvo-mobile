package me.onvo.shared.cards.rooms

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.result.getOrNull
import me.onvo.design.components.FactPill
import me.onvo.design.components.PillSurface
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.rooms.RoomFeed
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.RoomPace
import me.onvo.shared.cards.WhileVisible
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameWords

/**
 * Rooms that are open right now, side by side: of the popular games, or of one game.
 *
 * The rail runs to both edges and brings its own margins. It is not there while nobody knows of a
 * room, after an error and offline. Without any open room the popular games offer to be hosted.
 *
 * @param gameId null for the popular games.
 * @param air above and below, for a page where it stands between other things. Only while it is there.
 */
@Composable
fun RoomRail(
    modifier: Modifier = Modifier,
    gameId: String? = null,
    margin: Dp = OnvoSpacing.page,
    air: Dp = 0.dp,
) {
    val services = cardServices() ?: return
    val navigator = LocalNavigator.current
    val model = remember(services, gameId) { RoomRailModel(services.games, services.rooms, gameId) }
    val isOnline by services.network.isOnline.collectAsStateWithLifecycle()
    WhileVisible(RoomPace, model) { model.refresh() }
    // Something has to stay in place to keep asking.
    Column(modifier.fillMaxWidth()) {
        AnimatedVisibility(
            isOnline && (model.rooms.isNotEmpty() || model.hosts.isNotEmpty()),
            enter = OnvoTheme.motion.unfold,
            exit = OnvoTheme.motion.fold,
        ) {
            Box(Modifier.padding(vertical = air)) {
                RoomRailContent(
                    rooms = model.rooms,
                    hosts = model.hosts,
                    isOneGame = gameId != null,
                    margin = margin,
                    onSeeAll = { navigator.open(Route.Rooms(gameId)) },
                    onHost = { game -> navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom(game.id)) } },
                )
            }
        }
    }
}

@Composable
internal fun RoomRailContent(
    rooms: List<RoomItem>,
    hosts: List<Game>,
    isOneGame: Boolean,
    margin: Dp,
    onSeeAll: () -> Unit,
    onHost: (Game) -> Unit,
) {
    val title =
        when {
            rooms.isEmpty() -> "rooms.startWithFriends"
            isOneGame -> "rooms.title"
            else -> "rooms.playingNow"
        }
    val isLarge = isLargeText()
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr(title), Modifier.padding(horizontal = margin), actionTitle = tr("rooms.seeAll"), onAction = onSeeAll)
        if (rooms.isNotEmpty()) {
            val list = rememberLazyListState()
            LazyRow(
                state = list,
                contentPadding = PaddingValues(horizontal = margin),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
                flingBehavior = rememberSnapFlingBehavior(list),
            ) {
                items(rooms, key = { it.id }, contentType = { "room" }) { RoomCard(it, Modifier.width(if (isLarge) 300.dp else 280.dp).animateItem()) }
            }
        } else if (isLarge) {
            Column(Modifier.padding(horizontal = margin), Arrangement.spacedBy(OnvoSpacing.lg)) {
                hosts.forEach { HostGameTile(it, { onHost(it) }) }
            }
        } else {
            Row(Modifier.padding(horizontal = margin), Arrangement.spacedBy(OnvoSpacing.md)) {
                hosts.forEach { HostGameTile(it, { onHost(it) }, Modifier.weight(1f, fill = false).widthIn(max = 260.dp)) }
            }
        }
    }
}

/** A game to open a room for, with one tap. */
@Composable
fun HostGameTile(
    game: Game,
    onHost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.pressable(label = tr("rooms.create"), onClick = onHost),
        Arrangement.spacedBy(6.dp),
    ) {
        CoverImage(game.cover, GameWords.title(game), Modifier.fillMaxWidth(), radius = OnvoRadius.lg) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(OnvoSpacing.sm)
                    .size(28.dp)
                    .background(OnvoTheme.colors.action, CircleShape),
                Alignment.Center,
            ) { Icon(OnvoIcon.Plus, null, size = 16.dp, tint = OnvoTheme.colors.onAction) }
        }
        Text(
            GameWords.title(game),
            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            maxLines = if (isLargeText()) 3 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        FactPill(GameWords.players(game), icon = OnvoIcon.People, surface = PillSurface.Plain)
    }
}

@Stable
internal class RoomRailModel(
    private val games: GamesRepository,
    private val directory: RoomsRepository,
    private val gameId: String?,
) {
    private var feed by mutableStateOf(RoomFeed())
    private var hasLoaded = false

    val rooms: List<RoomItem> get() = feed.items.take(MOST)

    /** Only the popular games offer themselves. The page of a game has its own button. */
    val hosts: List<Game> get() = if (gameId == null && feed.items.isEmpty()) feed.games.take(HOSTS) else emptyList()

    suspend fun refresh() {
        if (!hasLoaded) return load()
        val games = feed.pages.firstOrNull() ?: return
        val entries = directory.directory(games.map { it.id }, isRefresh = true).getOrNull() ?: return
        // New rooms join at the end, so nothing on screen moves.
        feed = feed.update(entries, games).appendArrivals()
    }

    private suspend fun load() {
        val games = firstGames().ifEmpty { return }
        val entries = directory.directory(games.map { it.id }).getOrNull() ?: return
        feed = RoomFeed().append(games, entries).arrange()
        hasLoaded = true
    }

    private suspend fun firstGames(): List<Game> {
        if (gameId != null) return listOfNotNull(games.peek(gameId) ?: games.load(gameId).getOrNull()).filter { it.isMultiplayer }
        val popular = games.games(GameQuery(mode = GameQuery.Mode.Online, sort = GameQuery.Sort.Popular)).load(null)
        return popular
            .getOrNull()
            ?.items
            .orEmpty()
            .take(POPULAR)
    }

    private companion object {
        const val POPULAR = 12
        const val MOST = 10
        const val HOSTS = 2
    }
}
