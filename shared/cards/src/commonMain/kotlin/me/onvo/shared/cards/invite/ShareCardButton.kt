package me.onvo.shared.cards.invite

import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameCardState.Action

/** The one button of a game card. Its place stays the same while the state changes. */
@Composable
internal fun ShareCardButton(
    action: Action,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = true,
    /** A plain game is played, not joined. */
    isPlainGame: Boolean = false,
) {
    val look = look(action, isPlainGame) ?: return
    OnvoButton(
        title = look.title,
        onClick = { onAction(action) },
        modifier =
            modifier
                .then(if (fullWidth) Modifier else Modifier.animateContentSize(OnvoTheme.motion.control()))
                .semantics {
                    if (action is Action.Interest) selected = action.isOn
                    // TalkBack reads what the tap does. The tap itself stays with the button.
                    look.hint?.let { onClick(label = it, action = null) }
                },
        icon = look.icon,
        kind = if (look.isPrimary) ButtonKind.Primary else ButtonKind.Secondary,
        fullWidth = fullWidth,
        isLoading = action == Action.Loading,
        enabled = look.isEnabled,
    )
}

private data class Look(
    val title: String,
    val icon: OnvoIcon? = null,
    val isPrimary: Boolean = false,
    val isEnabled: Boolean = true,
    val hint: String? = null,
)

@Composable
@ReadOnlyComposable
private fun look(
    action: Action,
    isPlainGame: Boolean,
): Look? = when (action) {
    Action.None -> null
    Action.Loading -> Look(tr("common.loading"), isEnabled = false)
    Action.Retry -> Look(tr("rooms.retry"), OnvoIcon.Refresh)
    Action.Play -> Look(tr("invite.card.play"), OnvoIcon.Play, isPrimary = true)
    Action.View -> Look(tr("invite.card.viewGame"))
    Action.SignIn -> Look(tr(if (isPlainGame) "games.play.signIn" else "rooms.joinSignIn"), isPrimary = true)
    is Action.Join ->
        when {
            action.needsApproval -> Look(tr("rooms.request"), OnvoIcon.Hand, isPrimary = true)
            else -> Look(tr(if (action.isGuest) "rooms.joinGuest" else "rooms.join"), OnvoIcon.Door, isPrimary = true)
        }
    Action.ViewRoom -> Look(tr("invite.card.viewRoom"), OnvoIcon.Door)
    Action.Back -> Look(tr("rooms.back"), OnvoIcon.Door, isPrimary = true)
    Action.Locked -> Look(tr("rooms.state.locked"), OnvoIcon.Lock, isEnabled = false)
    Action.Full -> Look(tr("rooms.state.full"), OnvoIcon.People, isEnabled = false)
    is Action.Interest ->
        if (action.isOn) {
            Look(counted(InviteWords.joined, action.count), OnvoIcon.Check, hint = tr("stories.game.a11y.undoHint"))
        } else {
            Look(counted(tr("invite.in"), action.count), OnvoIcon.Hand, isPrimary = true, hint = tr("stories.game.a11y.imInHint"))
        }
    is Action.Manage ->
        if (action.hasRoom) {
            Look(tr("invite.manage"), OnvoIcon.Settings)
        } else {
            Look(InviteWords.interest(action.count), OnvoIcon.People, isPrimary = true)
        }
}

private fun counted(
    title: String,
    count: Int,
): String = if (count > 0) "$title · $count" else title

internal object InviteWords {
    /** The text ends in a drawn check on the web. Here an icon stands before it. */
    val joined: String
        @Composable @ReadOnlyComposable
        get() = tr("invite.joined").replace("✓", "").trim()

    /** How many people want to play. */
    @Composable
    @ReadOnlyComposable
    fun interest(count: Int): String = if (count > 0) tr("invite.interested", "count" to count) else tr("invite.looking")
}
