package me.onvo.design.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.LocalGlassState
import me.onvo.design.glass.glassSource

/** Whether a sheet, a dialog or a menu lies over the page. */
val LocalIsCovered = compositionLocalOf { false }

/**
 * The place of everything that lies over the app: sheets, dialogs, menus and messages. The shell puts it
 * around the whole app once, inside of the theme.
 *
 * Below it, [OnvoSheet], [ConfirmDialog], [ActionSheet] and [OnvoMenu] can be written anywhere. They cover
 * the bars of the app and keep the composition locals of the place they are written in.
 *
 * @param toasts the messages of the app. It is [LocalToasts] for everything below.
 */
@Composable
fun OnvoSheetHost(
    modifier: Modifier = Modifier,
    toasts: ToastCenter = LocalToasts.current,
    content: @Composable () -> Unit,
) {
    val host = remember { OverlayHostState() }
    val isCovered by remember { derivedStateOf { host.entries.any { !it.isClosing } } }
    CompositionLocalProvider(LocalOverlayHost provides host, LocalToasts provides toasts) {
        GlassScene(modifier.fillMaxSize()) {
            val glass = LocalGlassState.current
            Box(Modifier.fillMaxSize().glassSource()) {
                // TalkBack must not wander behind a sheet.
                Box(if (isCovered) Modifier.clearAndSetSemantics {} else Modifier) {
                    CompositionLocalProvider(LocalIsCovered provides isCovered, content = content)
                }
                for (entry in host.entries) {
                    if (entry.layer == OverlayLayer.Page) {
                        key(entry) { OverlayContent(entry, LocalOverlayHost provides host, LocalGlassState provides null) }
                    }
                }
            }
            for (entry in host.entries) {
                if (entry.layer == OverlayLayer.Floating) {
                    key(entry) { OverlayContent(entry, LocalOverlayHost provides host, LocalGlassState provides glass) }
                }
            }
            ToastHost(toasts)
        }
    }
}
