package me.onvo.composeApp.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.ServerNotice
import me.onvo.navigation.LocalNavigator

/** Opening a game while the player sits in a room of another one would end that room. */
@Composable
internal fun GameSwitchDialog(
    play: PlayCenter,
    games: GamesRepository,
) {
    val next by play.pendingSwitch.collectAsStateWithLifecycle()
    val request = next ?: return
    val title = games.peek(request.gameId)?.title
    ConfirmDialog(
        title = if (title == null) tr("shell.switchGame.untitled") else tr("shell.switchGame.title", "game" to title),
        message = tr("shell.switchGame.message"),
        confirmTitle = tr("shell.switchGame.confirm"),
        isDestructive = true,
        onConfirm = play::confirmSwitch,
        onDismiss = play::cancelSwitch,
    )
}

/**
 * An announcement of the server: a page of ours, or a message such as "an update is available".
 * The server decides who sees it and how often. Taking it away tells the server that it was seen.
 */
@Composable
internal fun ServerNotices(
    notice: ServerNotice?,
    onSeen: (String) -> Unit,
) {
    var shown by remember { mutableStateOf<ServerNotice?>(null) }
    LaunchedEffect(notice, shown) {
        if (shown != null || notice == null) return@LaunchedEffect
        shown = notice
        onSeen(notice.id)
    }
    when (val current = shown) {
        is ServerNotice.Dialog -> MessageNotice(current) { shown = null }
        is ServerNotice.WebPage -> PageNotice(current) { shown = null }
        null -> Unit
    }
}

@Composable
private fun MessageNotice(
    notice: ServerNotice.Dialog,
    onDismiss: () -> Unit,
) {
    val navigator = LocalNavigator.current
    OnvoDialog(
        // A message that must not be dismissed stays until its button is used, and comes back after it.
        onDismiss = { if (notice.isDismissible) onDismiss() },
        label = notice.title.orEmpty(),
    ) {
        notice.title?.let { Text(it, style = OnvoTheme.type.title2, modifier = Modifier.semantics { heading() }) }
        notice.body?.takeIf { it.isNotEmpty() }?.let { Text(it, style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary) }
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                title = notice.buttonLabel ?: tr("common.done"),
                onClick = {
                    notice.buttonUrl?.let(navigator::openUrl)
                    if (notice.isDismissible || notice.buttonUrl == null) onDismiss()
                },
            )
            if (notice.isDismissible && notice.buttonUrl != null) {
                OnvoButton(tr("common.cancel"), onClick = onDismiss, kind = ButtonKind.Plain)
            }
        }
    }
}
