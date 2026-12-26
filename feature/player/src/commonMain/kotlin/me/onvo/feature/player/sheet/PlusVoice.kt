package me.onvo.feature.player.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState

/** Why the microphone wears a plus: voice comes with rooms that are hosted with ONVO Plus. */
@Composable
internal fun PlusVoice(
    state: PlayerState,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    LaunchedEffect(Unit) { onIntent(PlayerIntent.LoadBenefits()) }
    val isMember = state.form.benefits?.voiceIncluded == true
    val isInRoom = state.room != null
    val message =
        when {
            isMember && isInRoom -> "player.plus.memberInRoom"
            isMember -> "player.plus.memberSolo"
            isInRoom -> "player.plus.inRoom"
            else -> "player.plus.solo"
        }
    Column(Modifier.fillMaxWidth()) {
        // The brand reads left to right in both languages.
        SheetHeader(OnvoFormat.leftToRight("ONVO Plus"), onClose = close)
        PanelPage {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg), Alignment.CenterHorizontally) {
                Box(Modifier.size(76.dp).background(OnvoTheme.colors.action, CircleShape), Alignment.Center) {
                    Icon(OnvoIcon.Mic, null, isSolid = true, size = 34.dp, tint = OnvoTheme.colors.onAction)
                }
                Text(
                    tr("player.plus.title"),
                    Modifier.semantics { heading() },
                    color = OnvoTheme.colors.text,
                    style = OnvoTheme.type.title,
                    textAlign = TextAlign.Center,
                )
                Text(tr(message), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout, textAlign = TextAlign.Center)
            }
            Card(Modifier.fillMaxWidth(), isRaised = true) {
                for (key in listOf("player.plus.voice", "player.plus.time", "player.plus.rooms")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                        Icon(OnvoIcon.Check, null, size = 18.dp, tint = OnvoTheme.colors.accent)
                        Text(tr(key), Modifier.weight(1f), color = OnvoTheme.colors.text, style = OnvoTheme.type.callout)
                    }
                }
            }
            OnvoButton(tr("player.plus.gotIt"), close, size = ButtonSize.Large, fullWidth = true)
            // The page of the membership says what the account has. Nothing is sold in this app.
            if (!isMember) {
                OnvoButton(
                    tr("player.plus.explore"),
                    { onIntent(PlayerIntent.OpenPlans) },
                    kind = ButtonKind.Plain,
                    fullWidth = true,
                )
            }
        }
    }
}
