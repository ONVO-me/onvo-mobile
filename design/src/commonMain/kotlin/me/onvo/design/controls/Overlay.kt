package me.onvo.design.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Something that lies over the whole app but is written where it belongs, inside of a screen.
 *
 * The host draws it with the composition locals of that screen. After the screen let go of it, the
 * host keeps it until it has moved out.
 */
@Stable
internal class OverlayEntry(
    val layer: OverlayLayer,
) {
    var locals by mutableStateOf<CompositionLocalContext?>(null)
    var content by mutableStateOf<@Composable (OverlayEntry) -> Unit>({})

    /** The screen no longer wants it. */
    var isClosing by mutableStateOf(false)

    /** Called by the content once it is out of sight. */
    var onGone: () -> Unit = {}
}

internal enum class OverlayLayer {
    /** Sheets and dialogs: solid, and visible through the glass of what lies above. */
    Page,

    /** Menus: glass. */
    Floating,
}

@Stable
internal class OverlayHostState {
    val entries = mutableStateListOf<OverlayEntry>()

    /** Another sheet or a dialog lies over this one. */
    fun covers(entry: OverlayEntry): Boolean =
        entries.drop(entries.indexOf(entry) + 1).any { it.layer == OverlayLayer.Page && !it.isClosing }

    fun add(entry: OverlayEntry) {
        entry.isClosing = false
        entry.onGone = { entries.remove(entry) }
        if (entry !in entries) entries.add(entry)
    }
}

internal val LocalOverlayHost = staticCompositionLocalOf<OverlayHostState?> { null }

/** Shows [content] in the host above, or right here when there is none, as in a picture of a single sheet. */
@Composable
internal fun Overlay(
    layer: OverlayLayer,
    content: @Composable (OverlayEntry) -> Unit,
) {
    val host = LocalOverlayHost.current
    val entry = remember { OverlayEntry(layer) }
    if (host == null) {
        content(entry)
        return
    }
    val locals = currentCompositionLocalContext
    SideEffect {
        entry.locals = locals
        entry.content = content
    }
    DisposableEffect(host) {
        host.add(entry)
        onDispose { entry.isClosing = true }
    }
}

@Composable
internal fun OverlayContent(
    entry: OverlayEntry,
    vararg values: androidx.compose.runtime.ProvidedValue<*>,
) {
    val locals = entry.locals ?: return
    CompositionLocalProvider(locals) {
        // A menu is written next to its button, but it is not part of the bar around it.
        CompositionLocalProvider(*values, LocalBarButtons provides BarButtons.None) { entry.content(entry) }
    }
}
