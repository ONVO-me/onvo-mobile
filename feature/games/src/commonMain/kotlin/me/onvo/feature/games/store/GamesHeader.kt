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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.ScreenEdge
import me.onvo.design.glass.glass
import me.onvo.design.glass.softEdge
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.design.theme.SystemBars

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

/** Leading + Build pill and trailing Rooms, Library, and Search actions matching ONVO 4.0.1. */
@Composable
internal fun GamesHeader(
    onCreate: () -> Unit,
    onRooms: () -> Unit,
    onLibrary: () -> Unit,
    onSearch: () -> Unit,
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
            OnArt(isOnArt) { GamesActionBar(onCreate, onRooms, onLibrary, onSearch, isOnArt) }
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
    onCreate: () -> Unit,
    onRooms: () -> Unit,
    onLibrary: () -> Unit,
    onSearch: () -> Unit,
    isOnArt: Boolean,
) {
    val surface = if (isOnArt) IconButtonSurface.GlassClear else IconButtonSurface.Glass
    val glassVariant = if (isOnArt) GlassVariant.Clear else GlassVariant.Regular
    val createLabel = tr("shell.tab.build")
    Row(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = OnvoSpacing.page),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .glass(variant = glassVariant, shape = CircleShape, isInteractive = true)
                .pressable(onClick = onCreate, label = createLabel, shape = CircleShape)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Plus, null, size = 16.dp, tint = OnvoTheme.colors.text)
            Text(
                createLabel,
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.text,
                maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(OnvoIcon.Door, tr("games.section.rooms"), onRooms, surface = surface)
            IconButton(OnvoIcon.Bookmark, tr("games.section.library"), onLibrary, surface = surface)
            Spacer(Modifier.width(4.dp))
            IconButton(OnvoIcon.Search, tr("games.search.open"), onSearch, surface = surface)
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
