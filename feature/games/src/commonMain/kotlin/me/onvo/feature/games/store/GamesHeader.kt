package me.onvo.feature.games.store

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.Choice
import me.onvo.design.components.PillsSize
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.glass.ScreenEdge
import me.onvo.design.glass.softEdge
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.design.theme.SystemBars
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent

/** What the section below the header tells it. */
@Stable
class GamesHeaderState {
    /** Content is under the header, so it dissolves towards the edge of the screen. */
    var isCovering: () -> Boolean by mutableStateOf({ false })

    /** Dark art is under the header. */
    var isOnArt: () -> Boolean by mutableStateOf({ false })

    /** A second line. */
    var below: (@Composable () -> Unit)? by mutableStateOf(null)

    /** The second line hangs over the content instead of pushing it down. */
    var isBelowFloating by mutableStateOf(false)
}

/** Measures how far a section has scrolled that knows nothing about the header. */
@Stable
internal class ScrollWatch : NestedScrollConnection {
    private var offset by mutableFloatStateOf(0f)
    val hasScrolled: Boolean by derivedStateOf { offset > 1f }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        // What is left of a pull means that the top is reached.
        offset = if (available.y > 0f) 0f else (offset - consumed.y).coerceAtLeast(0f)
        return Offset.Zero
    }
}

/** Top bar of the Games tab: contextual leading icon, Games/Build/Rooms segmented switch, trailing menu. */
@Composable
internal fun GamesHeader(
    part: GamesPart,
    isMember: Boolean,
    hasGames: Boolean,
    onSelectPart: (GamesPart) -> Unit,
    onSearchGames: () -> Unit,
    onAnalytics: () -> Unit,
    onToggleRoomsSearch: () -> Unit,
    onCreateRoom: () -> Unit,
    onLibrary: () -> Unit,
    onProjects: () -> Unit,
    onBuildChats: () -> Unit,
    state: GamesHeaderState,
    modifier: Modifier = Modifier,
) {
    val isOnArt by remember(state) { derivedStateOf { state.isOnArt() && !state.isCovering() } }
    val isCovering by remember(state) { derivedStateOf { state.isCovering() } }
    val shade = animateFloatAsState(if (isCovering) 1f else 0f, OnvoTheme.motion.fade(), label = "edge")
    if (isOnArt) SystemBars(isDark = true)
    val below = state.below
    val isFloating = state.isBelowFloating
    Layout(
        content = {
            Box(Modifier.softEdge(ScreenEdge.Top) { shade.value })
            OnArt(isOnArt) {
                GamesActionBar(
                    part = part,
                    isMember = isMember,
                    hasGames = hasGames,
                    onSelectPart = onSelectPart,
                    onSearchGames = onSearchGames,
                    onAnalytics = onAnalytics,
                    onToggleRoomsSearch = onToggleRoomsSearch,
                    onCreateRoom = onCreateRoom,
                    onLibrary = onLibrary,
                    onProjects = onProjects,
                    onBuildChats = onBuildChats,
                    isOnArt = isOnArt,
                )
            }
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) { below?.invoke() }
        },
        modifier = modifier.fillMaxWidth(),
    ) { (surface, bar, line), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val top = bar.measure(loose)
        val second = line.measure(loose)
        val height = top.height + second.height
        val back = surface.measure(Constraints.fixed(constraints.maxWidth, height + EdgeRoom.roundToPx()))
        layout(constraints.maxWidth, if (isFloating) top.height else height) {
            back.place(0, 0)
            top.place(0, 0)
            second.place(0, top.height)
        }
    }
}

@Composable
private fun GamesActionBar(
    part: GamesPart,
    isMember: Boolean,
    hasGames: Boolean,
    onSelectPart: (GamesPart) -> Unit,
    onSearchGames: () -> Unit,
    onAnalytics: () -> Unit,
    onToggleRoomsSearch: () -> Unit,
    onCreateRoom: () -> Unit,
    onLibrary: () -> Unit,
    onProjects: () -> Unit,
    onBuildChats: () -> Unit,
    isOnArt: Boolean,
) {
    val surface = if (isOnArt) IconButtonSurface.GlassClear else IconButtonSurface.Glass
    var menuOpen by remember { mutableStateOf(false) }
    val gamesLabel = tr("games.title")
    val buildLabel = tr("shell.tab.build")
    val roomsLabel = tr("games.section.rooms")
    val choices =
        remember(gamesLabel, buildLabel, roomsLabel) {
            persistentListOf(
                Choice(GamesPart.Games, gamesLabel),
                Choice(GamesPart.Create, buildLabel),
                Choice(GamesPart.Rooms, roomsLabel),
            )
        }

    Row(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = OnvoSpacing.page),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (part) {
            GamesPart.Games -> IconButton(OnvoIcon.Search, tr("search.title"), onSearchGames, surface = surface)
            GamesPart.Create -> IconButton(OnvoIcon.Chart, tr("studio.tab.analytics"), onAnalytics, surface = surface)
            GamesPart.Rooms -> IconButton(OnvoIcon.Search, tr("rooms.search"), onToggleRoomsSearch, surface = surface)
        }

        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            SegmentedPills(
                selection = part,
                choices = choices,
                onSelect = onSelectPart,
                size = PillsSize.Compact,
                label = gamesLabel,
                modifier = Modifier.widthIn(min = 210.dp, max = 340.dp),
            )
        }

        if (part == GamesPart.Create) {
            SlotContent(Slot.GamesBuildMenu)
        } else {
            val items =
                buildList {
                    if (part == GamesPart.Rooms) {
                        add(
                            MenuEntry(
                                title = tr(if (isMember) "rooms.create" else "rooms.signInToHost"),
                                icon = OnvoIcon.Plus,
                            ) { onCreateRoom() },
                        )
                    }
                    add(
                        MenuEntry(
                            title = tr("games.section.library"),
                            icon = OnvoIcon.Bookmark,
                            startsSection = part == GamesPart.Rooms,
                        ) { onLibrary() },
                    )
                    if (isMember) {
                        add(MenuEntry(tr("studio.list.title"), OnvoIcon.Games) { onProjects() })
                        add(MenuEntry(tr("build.chats.title"), OnvoIcon.Clock) { onBuildChats() })
                        if (hasGames) {
                            add(MenuEntry(tr("studio.tab.analytics"), OnvoIcon.Chart) { onAnalytics() })
                        }
                    }
                }
            Box {
                IconButton(OnvoIcon.More, tr("share.more"), { menuOpen = true }, surface = surface)
                OnvoMenu(menuOpen, { menuOpen = false }, items)
            }
        }
    }
}

/** The dark look of the app over dark art. The content keeps its state when that changes. */
@Composable
private fun OnArt(
    isOnArt: Boolean,
    content: @Composable () -> Unit,
) {
    val current by rememberUpdatedState(content)
    val kept = remember { movableContentOf { current() } }
    if (isOnArt) {
        OnvoTheme(isDark = true, language = LocalLanguage.current, reduceMotion = LocalReduceMotion.current) { kept() }
    } else {
        kept()
    }
}

/** The soft edge ends below the buttons. */
private val EdgeRoom = 24.dp
