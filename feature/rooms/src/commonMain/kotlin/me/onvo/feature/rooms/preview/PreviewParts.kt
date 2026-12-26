package me.onvo.feature.rooms.preview

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Instant
import me.onvo.core.format.OnvoCountry
import me.onvo.design.components.Card
import me.onvo.design.components.FactPill
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.media.CoverPlaceholder
import me.onvo.design.media.ImageAbsence
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomMark
import me.onvo.domain.rooms.RoomProblem
import me.onvo.feature.rooms.parts.Countdown
import me.onvo.feature.rooms.parts.rememberTimeLeft
import me.onvo.feature.rooms.parts.unknownRoom
import me.onvo.feature.rooms.preview.PreviewContract.Intent
import me.onvo.feature.rooms.preview.PreviewContract.State
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.rooms.RoomRow
import me.onvo.shared.cards.rooms.RoomTaps
import me.onvo.shared.cards.rooms.RoomWords
import me.onvo.shared.cards.rooms.roomMenu

/** The art of the game with the way out and the menu on top of it. */
@Composable
internal fun PreviewHeader(
    state: State,
    taps: RoomTaps,
) {
    val game = state.game
    Box(Modifier.fillMaxWidth().height(200.dp).clip(OnvoShape.sheet)) {
        RemoteImage(game?.cover, null, Modifier.matchParentSize()) {
            CoverPlaceholder(game?.title.orEmpty(), showsInitial = it == ImageAbsence.Missing)
        }
        Box(Modifier.fillMaxWidth().height(90.dp).background(OnvoGradient.ArtTop))
        Row(Modifier.fillMaxWidth().padding(OnvoSpacing.sm), Arrangement.SpaceBetween) {
            val dismiss = LocalSheetDismiss.current
            IconButton(OnvoIcon.Close, tr("common.close"), { dismiss?.invoke() }, surface = IconButtonSurface.GlassClear)
            if (game != null) {
                var isOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(OnvoIcon.More, tr("rooms.setup.more"), { isOpen = true }, surface = IconButtonSurface.GlassClear)
                    OnvoMenu(isOpen, { isOpen = false }, previewMenu(state, game, taps))
                }
            }
        }
    }
}

@Composable
private fun previewMenu(
    state: State,
    game: Game,
    taps: RoomTaps,
): List<MenuEntry> {
    val room = state.room?.takeUnless { state.isGone }
    if (room != null) return roomMenu(RoomItem(game, room), taps)
    return listOf(MenuEntry(tr("rooms.gameDetails"), OnvoIcon.Info) { taps.openGame(unknownRoom(game, state.roomId)) })
}

/** What is known about the room and its game. */
@Composable
internal fun PreviewFacts(
    state: State,
    onRetry: () -> Unit,
    onOpenGame: (Game) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        val room = state.room
        if (state.isChecking) {
            FactsSkeleton()
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(access(state), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
                if (room != null) {
                    Text(RoomWords.name(room), Modifier.semantics { heading() }, style = OnvoTheme.type.title)
                    if (!state.isGone) Seats(room)
                }
            }
        }
        if (state.isGone) InfoNote(tr("player.error.unavailable"), icon = OnvoIcon.Door)
        staleNote(state)?.let { note ->
            InfoNote(
                note,
                icon = if (state.isOnline) OnvoIcon.Alert else OnvoIcon.Offline,
                tone = NoteTone.Warning,
                actionTitle = tr("rooms.retry"),
                onAction = onRetry,
            )
        }
        if (room != null && room.allowedCountries.isNotEmpty() && !state.isGone) Countries(room)
        state.game?.let { GameCard(it) { onOpenGame(it) } }
    }
}

@Composable
private fun FactsSkeleton() {
    val label = tr("rooms.preview.checking")
    Column(
        Modifier.skeleton().clearAndSetSemantics { contentDescription = label },
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        SkeletonLine(width = 110.dp, height = 10.dp)
        SkeletonLine(width = 210.dp, height = 22.dp)
        SkeletonLine(width = 150.dp)
    }
}

/** "Open room · Guests welcome · Private link" */
@Composable
private fun access(state: State): String {
    if (state.needsAccount) return tr("rooms.game.signIn")
    val room = state.room
    if (state.isGone || room == null) return tr("rooms.state.gone")
    val mark = RoomMark.of(room)
    val parts =
        buildList {
            add(tr(mark?.titleKey ?: "rooms.state.open"))
            if (!state.isMember && state.game?.allowsGuests == true && room.allowGuests) add(tr("rooms.state.guests"))
            if (room.requiresCode && mark != RoomMark.Code) add(tr("rooms.state.code"))
            if (!room.listed) add(tr("rooms.state.private"))
        }
    return parts.joinToString(" · ")
}

/** The counts, larger than the dots can say them. */
@Composable
private fun Seats(room: Room) {
    val words =
        listOf(
            tr("rooms.seats", "occupied" to room.occupied, "capacity" to room.capacity),
            tr("rooms.playing", "count" to room.playing),
        ).joinToString(" · ")
    FlowLayout(spacing = 10.dp, lineSpacing = 6.dp) {
        SeatMeter(room.occupied, room.capacity, Modifier.align(Alignment.CenterVertically).clearAndSetSemantics {}, showsText = false)
        Text(words, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

@Composable
private fun Countries(room: Room) {
    val language = LocalLanguage.current
    val words = tr("rooms.a11y.countries", "countries" to RoomWords.countries(room.allowedCountries, language))
    Column(Modifier.clearAndSetSemantics { contentDescription = words }, Arrangement.spacedBy(6.dp)) {
        Text(tr("rooms.setup.countries"), style = OnvoTheme.type.label)
        FlowLayout(spacing = 6.dp, lineSpacing = 6.dp) {
            // A room for half of the world would bury the button.
            for (code in room.allowedCountries.take(COUNTRIES)) {
                FactPill(OnvoCountry.byCode[code.uppercase()]?.label(language) ?: code)
            }
            if (room.allowedCountries.size > COUNTRIES) FactPill("+" + (room.allowedCountries.size - COUNTRIES))
        }
    }
}

@Composable
private fun GameCard(
    game: Game,
    onOpen: () -> Unit,
) {
    Card(isRaised = true) {
        Row(
            Modifier.pressable(label = tr("rooms.gameDetails"), onClick = onOpen).semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            CoverImage(game.cover, GameWords.title(game), Modifier.width(44.dp), CoverAspect.Square, OnvoRadius.md)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                val lines = if (isLargeText()) 4 else 2
                Text(GameWords.title(game), style = OnvoTheme.type.headline, maxLines = lines, overflow = TextOverflow.Ellipsis)
                Text(GameWords.handle(game.creator), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary, maxLines = 1)
            }
            Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
        }
        val text = game.text(LocalLanguage.current).description
        if (text.isNotBlank()) Description(text)
    }
}

/** Three lines are enough to know the game. A tap shows the rest. */
@Composable
private fun Description(text: String) {
    var isOpen by remember(text) { mutableStateOf(false) }
    var isCut by remember(text) { mutableStateOf(false) }
    Text(
        text,
        if (isCut || isOpen) Modifier.pressable({ isOpen = !isOpen }, scale = 1f) else Modifier,
        style = OnvoTheme.type.callout,
        color = OnvoTheme.colors.textSecondary,
        maxLines = if (isOpen) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!isOpen) isCut = it.hasVisualOverflow },
    )
}

@Composable
private fun staleNote(state: State): String? = when {
    !state.isOnline || state.problem == RoomProblem.Offline -> tr("player.error.offline_device")
    state.problem == RoomProblem.Unreachable -> tr("player.error.service_unavailable")
    else -> null
}

/** Open rooms of the same game, after this one ended. */
@Composable
internal fun PreviewOthers(items: List<RoomItem>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("rooms.preview.others"))
        for (item in items) RoomRow(item)
    }
}

/** The main button with inviting and copying next to it. */
@Composable
internal fun PreviewBar(
    state: State,
    onIntent: (Intent) -> Unit,
    onHost: (Game) -> Unit,
    taps: RoomTaps,
) {
    val game = state.game
    val room = state.room
    val more: @Composable () -> Unit = {
        if (!state.isGone && game != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                if (state.isMember && !game.isLink && room != null) {
                    IconButton(
                        OnvoIcon.PersonPlus,
                        tr("invite.title.room"),
                        { taps.invite(RoomItem(game, room)) },
                        surface = IconButtonSurface.Fill,
                        size = 52.dp,
                    )
                }
                IconButton(
                    OnvoIcon.Link,
                    tr("share.copyLink"),
                    { taps.copyLink(room?.let { RoomItem(game, it) } ?: unknownRoom(game, state.roomId)) },
                    surface = IconButtonSurface.Fill,
                    size = 52.dp,
                )
            }
        }
    }
    val outer = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md)
    if (isLargeText()) {
        Column(outer, Arrangement.spacedBy(OnvoSpacing.sm)) {
            MainButton(state, onIntent, onHost, Modifier.fillMaxWidth())
            more()
        }
    } else {
        Row(outer, Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            MainButton(state, onIntent, onHost, Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 400.dp))
            more()
        }
    }
}

@Composable
private fun MainButton(
    state: State,
    onIntent: (Intent) -> Unit,
    onHost: (Game) -> Unit,
    modifier: Modifier,
) {
    val action = state.action
    val game = state.game
    val motion = OnvoTheme.motion
    val kind =
        when {
            state.blockedUntil != null -> BarKind.Wait(tr("player.error.try_later"), state.blockedUntil, null)
            // The room decides what comes after zero.
            action is RoomAction.HostAway -> BarKind.Wait(tr("player.host.away"), action.until, Intent.Refresh)
            state.isGone && game != null -> BarKind.Host(game)
            else -> BarKind.Main
        }
    AnimatedContent(kind, modifier, { motion.swap() }, contentKey = { it::class }) { shown ->
        when (shown) {
            is BarKind.Wait -> Waiting(shown.text, shown.until) { shown.after?.let(onIntent) }
            is BarKind.Host ->
                OnvoButton(
                    tr(if (state.isMember) "rooms.create" else "rooms.signInToHost"),
                    { onHost(shown.game) },
                    icon = OnvoIcon.Plus,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            BarKind.Main ->
                OnvoButton(
                    tr(action?.titleKey() ?: "rooms.join"),
                    { onIntent(Intent.Press) },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                    isLoading = state.entry != null,
                    enabled = state.canPress || state.entry != null,
                )
        }
    }
}

/** More countries than this are a number. */
private const val COUNTRIES = 6

private sealed interface BarKind {
    data class Wait(
        val text: String,
        val until: Instant,
        val after: Intent?,
    ) : BarKind

    data class Host(
        val game: Game,
    ) : BarKind

    data object Main : BarKind
}

/** In the place of the button while only time can help. */
@Composable
private fun Waiting(
    text: String,
    until: Instant,
    onOver: () -> Unit,
) {
    val left = rememberTimeLeft(until)
    val over by rememberUpdatedState(onOver)
    LaunchedEffect(until, left == Duration.ZERO) { if (left == Duration.ZERO) over() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(OnvoShape.pill)
            .background(OnvoTheme.colors.fill)
            .heightIn(min = 52.dp)
            .padding(horizontal = OnvoSpacing.lg),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        Label(text, Modifier.weight(1f, fill = false), color = OnvoTheme.colors.textSecondary, maxLines = 2)
        Countdown(left)
    }
}
