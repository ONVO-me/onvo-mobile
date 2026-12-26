package me.onvo.feature.notifications.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Asks for push notifications in the place where their use is plain to see. */
@Composable
internal fun PushCard(
    prompt: PushPrompt,
    onIntent: (NotificationsIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Card(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(FaceSize).background(colors.action, CircleShape), Alignment.Center) {
                Icon(OnvoIcon.Bell, null, isSolid = true, size = 22.dp, tint = colors.onAction)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.xs)) {
                Text(tr("alerts.push.title"), Modifier.semantics { heading() }, style = OnvoTheme.type.headline)
                Text(tr("alerts.push.text"), style = OnvoTheme.type.meta, color = colors.textSecondary)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            OnvoButton(
                title = tr(if (prompt == PushPrompt.Settings) "alerts.push.settings" else "alerts.push.action"),
                onClick = { onIntent(NotificationsIntent.AllowPush) },
                size = ButtonSize.Small,
            )
            OnvoButton(
                title = tr("alerts.push.later"),
                onClick = { onIntent(NotificationsIntent.HidePush) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
            )
        }
    }
}
