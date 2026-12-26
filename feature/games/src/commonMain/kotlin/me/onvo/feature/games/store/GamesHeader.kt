package me.onvo.feature.games.store

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.CappedText
import me.onvo.design.components.Choice
import me.onvo.design.components.PillsSize
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.glass.ScreenEdge
import me.onvo.design.glass.softEdge
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.design.theme.SystemBars
import me.onvo.navigation.GamesSection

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

/** Store, Rooms and Library, and the way to the search or to a room of one's own. */
@Composable
internal fun GamesHeader(
    section: GamesSection,
    onSection: (GamesSection) -> Unit,
    onSearch: () -> Unit,
    onHost: () -> Unit,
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
            OnArt(isOnArt) { SectionBar(section, onSection, onSearch, onHost, isOnArt) }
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
private fun SectionBar(
    section: GamesSection,
    onSection: (GamesSection) -> Unit,
    onSearch: () -> Unit,
    onHost: () -> Unit,
    isOnArt: Boolean,
) {
    val language = LocalLanguage.current
    val names = GamesSection.entries.map { tr("games.section.${it.name.lowercase()}") }
    val choices =
        remember(language) { GamesSection.entries.mapIndexed { index, value -> Choice(value, names[index]) }.toImmutableList() }
    Row(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = OnvoSpacing.page),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            // Three words beside a button leave no room to grow. The names must stay whole.
            CappedText(max = 1.1f) {
                SegmentedPills(section, choices, onSection, size = PillsSize.Compact, label = tr("games.section.label"))
            }
        }
        if (section == GamesSection.Rooms) {
            IconButton(OnvoIcon.Plus, tr("rooms.create"), onHost, surface = IconButtonSurface.GlassAction)
        } else {
            IconButton(
                OnvoIcon.Search,
                tr("games.search.open"),
                onSearch,
                surface = if (isOnArt) IconButtonSurface.GlassClear else IconButtonSurface.Glass,
            )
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
