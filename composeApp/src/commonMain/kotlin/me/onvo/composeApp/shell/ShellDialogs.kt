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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.people.Author
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.ServerNotice
import me.onvo.feature.settings.account.ProfileSetup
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
 * Orchestrates all server-driven modal interruptions in strict priority order:
 * `webPage -> dialog -> profileSetup`, waiting until the app is foregrounded and free of sheets
 * or fullscreen play, and re-arming cleanly on background/foreground cycles.
 */
@Composable
internal fun ServerMessages(
    webPage: ServerNotice.WebPage?,
    dialog: ServerNotice.Dialog?,
    profilePrompt: String?,
    viewer: Author?,
    isPlus: Boolean,
    isFree: Boolean,
    onSeen: (String) -> Unit,
    onSkipWebPage: (String) -> Unit,
    onDismissProfilePrompt: (String) -> Unit,
) {
    var activePage by remember { mutableStateOf<ServerNotice.WebPage?>(null) }
    var activeDialog by remember { mutableStateOf<ServerNotice.Dialog?>(null) }
    var isForeground by remember { mutableStateOf(true) }

    LifecycleEventEffect(Lifecycle.Event.ON_START) { isForeground = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        isForeground = false
        // Re-arm dismissed state on background so fresh server messages can appear upon return.
        activePage = null
        activeDialog = null
    }

    LaunchedEffect(isForeground, isFree, webPage, dialog, activePage, activeDialog) {
        if (!isForeground || !isFree || activePage != null || activeDialog != null) return@LaunchedEffect
        when {
            webPage != null -> activePage = webPage
            dialog != null -> {
                activeDialog = dialog
                onSeen(dialog.id)
            }
        }
    }

    activePage?.let { page ->
        PageNotice(
            notice = page,
            viewer = viewer,
            isPlus = isPlus,
            onShown = { onSeen(page.id) },
            onSkip = {
                activePage = null
                onSkipWebPage(page.id)
            },
            onDismiss = { activePage = null },
        )
        return
    }

    activeDialog?.let { current ->
        MessageNotice(current) { activeDialog = null }
        return
    }

    if (isForeground && isFree && profilePrompt != null && viewer?.id == profilePrompt) {
        ProfileSetup(
            accountID = profilePrompt,
            isPrompt = true,
            onDismiss = { onDismissProfilePrompt(profilePrompt) },
        )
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
