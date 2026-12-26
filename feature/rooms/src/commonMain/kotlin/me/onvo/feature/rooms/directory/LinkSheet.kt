package me.onvo.feature.rooms.directory

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.parts.LinkField
import me.onvo.feature.rooms.parts.LinkState

/** For an invitation that came in another app: one field, and one tap to paste. */
@Composable
internal fun LinkSheet(
    state: LinkState,
    onText: (String) -> Unit,
    onRetry: () -> Unit,
    onHost: (Game) -> Unit,
    onPaste: () -> Unit,
    hostTitle: String,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LinkSheetContent(state, onText, onRetry, onHost, onPaste, hostTitle, focus)
}

@Composable
internal fun LinkSheetContent(
    state: LinkState,
    onText: (String) -> Unit,
    onRetry: () -> Unit,
    onHost: (Game) -> Unit,
    onPaste: () -> Unit,
    hostTitle: String,
    focus: FocusRequester? = null,
) {
    SheetHeader(tr("rooms.link.title"))
    Column(Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl)) {
        Text(
            tr("rooms.link.body"),
            Modifier.padding(bottom = OnvoSpacing.lg),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
        )
        LinkField(state, onText, onRetry, onHost, hostTitle, onPaste = onPaste, focusRequester = focus)
    }
}
