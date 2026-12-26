package me.onvo.shared.cards.picker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.state.LoadState
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SearchField
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.rooms.Room
import me.onvo.domain.session.member
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameScore
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.rooms.OpenRoomRow

/**
 * Chooses a game to share: as itself, as an invitation, or as one of its open rooms.
 *
 *     if (picks) GamePicker(onPick = { draft = draft.copy(game = it) }, onDismiss = { picks = false })
 *
 * It closes itself after a choice.
 *
 * @param allowsRooms also offers invitations and open rooms, not only games.
 * @param first the section that is open at the start. Only with [allowsRooms].
 * @param title null says that something is shared.
 */
@Composable
fun GamePicker(
    onPick: (GameRef) -> Unit,
    onDismiss: () -> Unit,
    allowsRooms: Boolean = true,
    first: PickerSection = PickerSection.Games,
    title: String? = null,
    prompt: String? = null,
) {
    OnvoSheet(onDismiss, SheetStyle.Tall) {
        GamePickerPage(
            onPick = {
                onPick(it)
                onDismiss()
            },
            allowsRooms = allowsRooms,
            first = first,
            title = title,
            prompt = prompt,
        )
    }
}

/** The same without a sheet around it, for a sheet that already is there. */
@Composable
fun GamePickerPage(
    onPick: (GameRef) -> Unit,
    modifier: Modifier = Modifier,
    allowsRooms: Boolean = true,
    first: PickerSection = PickerSection.Games,
    title: String? = null,
    prompt: String? = null,
) {
    val services = cardServices() ?: return
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val model =
        remember(services) {
            GamePickerModel(scope, services.games, services.library, if (allowsRooms) first else PickerSection.Games)
        }
    val state by model.state.collectAsStateWithLifecycle(remember(model) { model.first() })
    val session by services.session.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.load() }
    val pick = { ref: GameRef ->
        haptics.select()
        onPick(ref)
    }
    GamePickerContent(
        state = state,
        title = title ?: tr(if (allowsRooms) "inbox.composer.attach" else "feed.prompt.game"),
        prompt = prompt ?: tr("inbox.picker.search"),
        allowsRooms = allowsRooms,
        // Guests have no shelves.
        hasShelves = session.member != null,
        onSection = model::show,
        onShelf = model::show,
        onSearch = model::search,
        onGame = { game ->
            when (state.section) {
                PickerSection.Games -> pick(GameRef.of(game))
                PickerSection.Invite -> pick(GameRef.of(game, GameShareKind.Invite))
                PickerSection.Rooms -> model.toggle(game)
            }
        },
        onAppear = model::appeared,
        onRetry = model::load,
        onRetryMore = model::retryMore,
        modifier = modifier,
    ) { game ->
        val rooms by remember(game.id) { services.rooms.live(game.id) }.collectAsStateWithLifecycle(LoadState.Loading)
        OpenRoomsOf(
            rooms,
            onPick = { pick(GameRef.of(game, GameShareKind.Room, it.id)) },
            onRetry = { scope.launch { services.rooms.refresh(game.id) } },
        )
    }
}

@Composable
internal fun GamePickerContent(
    state: GamePickerState,
    title: String,
    prompt: String,
    allowsRooms: Boolean,
    hasShelves: Boolean,
    onSection: (PickerSection) -> Unit,
    onShelf: (PickerShelf) -> Unit,
    onSearch: (String) -> Unit,
    onGame: (Game) -> Unit,
    onAppear: (Game) -> Unit,
    onRetry: () -> Unit,
    onRetryMore: () -> Unit,
    modifier: Modifier = Modifier,
    openRooms: @Composable (Game) -> Unit,
) {
    // Another section or shelf starts at its top.
    val list = remember(state.section, state.shelf) { LazyListState() }
    val focus = LocalFocusManager.current
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) focus.clearFocus() }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetHeader(title)
        Column(
            Modifier.widthIn(max = OnvoSize.readable).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            SearchField(state.text, onSearch, prompt)
            if (allowsRooms) {
                SegmentedPills(
                    state.section,
                    persistentListOf(
                        Choice(PickerSection.Games, tr("inbox.picker.games")),
                        Choice(PickerSection.Invite, tr("inbox.picker.invite")),
                        Choice(PickerSection.Rooms, tr("inbox.picker.rooms")),
                    ),
                    onSection,
                    fullWidth = true,
                )
            }
            if (hasShelves && state.section != PickerSection.Rooms) {
                ChipBar(
                    state.shelf,
                    persistentListOf(
                        Choice(PickerShelf.All, tr("games.genre.all")),
                        Choice(PickerShelf.Played, tr("games.library.played")),
                        Choice(PickerShelf.Saved, tr("games.library.saved")),
                    ),
                    onShelf,
                    margin = 0.dp,
                )
            }
        }
        val isRooms = state.section == PickerSection.Rooms
        when {
            state.error != null ->
                EmptyState(
                    icon = OnvoIcon.Offline,
                    title = tr(if (isRooms) "inbox.picker.roomsError" else "inbox.picker.gamesError"),
                    message = state.error.text(),
                ) { OnvoButton(tr("dm.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary) }
            state.games.isEmpty() && state.isSearching ->
                SkeletonList(modifier = Modifier.widthIn(max = OnvoSize.readable)) { PickedGameSkeleton() }
            state.games.isEmpty() && state.text.isNotBlank() ->
                EmptyState(icon = OnvoIcon.Search, title = tr("inbox.picker.noMatches")) {
                    OnvoButton(tr("inbox.picker.clear"), { onSearch("") }, kind = ButtonKind.Secondary)
                }
            state.games.isEmpty() ->
                EmptyState(
                    icon = if (isRooms) OnvoIcon.Door else OnvoIcon.Games,
                    title = tr(if (isRooms) "inbox.picker.noRooms" else "inbox.picker.noGames"),
                )
            else ->
                LazyColumn(
                    Modifier.fillMaxWidth(),
                    list,
                    PaddingValues(bottom = OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(state.games, key = { it.id }) { game ->
                        LaunchedEffect(game.id) { onAppear(game) }
                        val isExpanded = state.expanded == game.id
                        Column(Modifier.widthIn(max = OnvoSize.readable).animateItem()) {
                            PickedGameRow(game, isRooms, isExpanded, { onGame(game) })
                            AnimatedVisibility(
                                isExpanded,
                                enter = OnvoTheme.motion.unfold,
                                exit = OnvoTheme.motion.fold,
                            ) { openRooms(game) }
                        }
                    }
                    item { LoadMoreFooter(state.isLoadingMore, state.moreError, onRetryMore) }
                }
        }
    }
}

@Composable
private fun PickedGameSkeleton() = Row(
    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = 10.dp),
    Arrangement.spacedBy(OnvoSpacing.md),
    Alignment.CenterVertically,
) {
    SkeletonBox(Modifier.size(64.dp), OnvoRadius.lg)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SkeletonLine(width = 150.dp)
        SkeletonLine(width = 84.dp, height = 10.dp)
        SkeletonLine(width = 112.dp, height = 10.dp)
    }
}

@Composable
private fun PickedGameRow(
    game: Game,
    showsRooms: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressableRow(onClick = onClick)
            .semantics { if (showsRooms) selected = isExpanded }
            .padding(horizontal = OnvoSpacing.page, vertical = 10.dp),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        if (!isLargeText()) {
            CoverImage(game.cover, GameWords.title(game), Modifier.width(64.dp), CoverAspect.Square, OnvoRadius.lg)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                GameWords.title(game),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Label(GameWords.handle(game.creator), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                if (game.ratingAverage != null) GameScore(game)
                val fact = if (showsRooms) tr("inbox.picker.roomCount", "count" to (game.publicRooms ?: 0)) else GameWords.players(game)
                Label(fact, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
        }
        if (showsRooms) {
            val turn by animateFloatAsState(if (isExpanded) 180f else 0f, OnvoTheme.motion.control())
            Icon(OnvoIcon.ChevronDown, null, Modifier.rotate(turn), size = 20.dp, tint = OnvoTheme.colors.textTertiary)
        }
    }
}

@Composable
internal fun OpenRoomsOf(
    rooms: LoadState<List<Room>>,
    onPick: (Room) -> Unit,
    onRetry: () -> Unit,
) {
    Box(Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.md)) {
        when (rooms) {
            LoadState.Idle, LoadState.Loading -> SkeletonRow(Modifier.skeleton(), avatar = 0.dp, margin = 0.dp)
            is LoadState.Failed ->
                InfoNote(
                    tr("inbox.picker.roomsError"),
                    icon = OnvoIcon.Alert,
                    tone = NoteTone.Danger,
                    actionTitle = tr("dm.retry"),
                    onAction = onRetry,
                )
            is LoadState.Loaded -> {
                val open = rooms.content.filter { it.hasOpenSeat }
                if (open.isEmpty()) {
                    Hint(tr("inbox.picker.noRooms"), Modifier.padding(OnvoSpacing.lg))
                } else {
                    GroupedSection(isRaised = true) { open.forEach { room -> OpenRoomRow(room, { onPick(room) }) } }
                }
            }
        }
    }
}
