package me.onvo.feature.player.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import me.onvo.design.components.Card
import me.onvo.design.components.Hint
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText

/** The invitation to the room: to friends in ONVO, to another app, or as a link. */
@Composable
internal fun InvitePanel(
    state: PlayerState,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) = Column(Modifier.fillMaxWidth()) {
    SheetHeader(tr("player.bar.inviteFriends"), onClose = close)
    PanelPage {
        val room = state.room ?: return@PanelPage
        val link = state.inviteLink ?: return@PanelPage
        Card(Modifier.fillMaxWidth(), isRaised = true) {
            Text(PlayerText.roomName(room.listing), color = OnvoTheme.colors.text, style = OnvoTheme.type.headline)
            Text(
                link.removePrefix("https://"),
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            if (state.session.hasAccount) {
                OnvoButton(
                    tr("player.room.sendInOnvo"),
                    { onIntent(PlayerIntent.SendInvite) },
                    icon = OnvoIcon.Send,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
            AdaptiveRow(2) { index, modifier ->
                if (index == 0) {
                    OnvoButton(tr("player.room.copy"), { onIntent(PlayerIntent.CopyInvite) }, modifier, OnvoIcon.Copy, ButtonKind.Secondary)
                } else {
                    OnvoButton(
                        tr("player.room.share"),
                        { onIntent(PlayerIntent.ShareInvite) },
                        modifier,
                        OnvoIcon.Share,
                        ButtonKind.Secondary,
                    )
                }
            }
            Hint(PlayerText.accessNote(room.listing))
        }
    }
}
