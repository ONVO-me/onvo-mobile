package me.onvo.feature.rooms.create

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.feature.rooms.create.CreateContract.Hosted
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.parts.RoomText

/** What this plan allows, in the numbers of the service, and what Plus adds to it. */
@Composable
internal fun PlanNote(
    benefits: RoomBenefits,
    onPlans: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        val length = benefits.lifetimeSeconds
        val time =
            when (length) {
                null -> tr("rooms.plan.time")
                else -> tr("rooms.plan.lifetime", "time" to RoomText.lifetime(length, LocalLanguage.current))
            }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Hint(time, icon = OnvoIcon.Clock)
            Hint(tr("rooms.plan.hosted", "count" to benefits.hostedRooms), icon = OnvoIcon.Door)
        }
        if (benefits.tier == "free") PlusFacts(onPlans)
    }
}

@Composable
private fun PlusFacts(onPlans: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(OnvoShape.xxl)
            .background(OnvoTheme.colors.accentSoft)
            .padding(OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Text(tr("rooms.plan.headline"), Modifier.semantics { heading() }, style = OnvoTheme.type.headline)
        PlusFact(OnvoIcon.Mic, "rooms.plan.voice")
        PlusFact(OnvoIcon.Clock, "rooms.plan.time")
        PlusFact(OnvoIcon.Door, "rooms.plan.rooms")
        OnvoButton(tr("rooms.plan.explore"), onPlans, kind = ButtonKind.Secondary, fullWidth = true)
    }
}

@Composable
private fun PlusFact(
    icon: OnvoIcon,
    key: String,
) = Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.Top) {
    Icon(icon, null, size = 19.dp, tint = OnvoTheme.colors.accent)
    Text(tr(key), Modifier.weight(1f), style = OnvoTheme.type.callout)
}

/** The limit of the plan is reached. Ending one of these makes room, and the new one opens by itself. */
@Composable
internal fun HostedRooms(
    state: Hosted,
    onIntent: (Intent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        InfoNote(tr("player.error.room_limit"), icon = OnvoIcon.Door, tone = NoteTone.Warning)
        if (state.isLoading) {
            SkeletonBox(Modifier.fillMaxWidth().height(96.dp).skeleton())
        } else {
            if (state.rooms.isNotEmpty()) SectionHeader(tr("rooms.hosting.title"))
            for (room in state.rooms) {
                Card(isRaised = true) {
                    Text(
                        RoomText.isolated(room.name),
                        style = OnvoTheme.type.headline,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowLayout {
                        OnvoButton(
                            tr("rooms.back"),
                            { onIntent(Intent.ReturnTo(room)) },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                        )
                        OnvoButton(
                            tr("player.room.end"),
                            { onIntent(Intent.AskToEnd(room)) },
                            kind = ButtonKind.Destructive,
                            size = ButtonSize.Small,
                            isLoading = room.id in state.ending,
                            enabled = state.ending.isEmpty() || room.id in state.ending,
                        )
                    }
                }
            }
            Hint(tr("rooms.hosting.elsewhere"))
        }
        if (state.hasFailed) Hint(tr("player.error.unknown"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
    }
    state.asksToEnd?.let { room ->
        ConfirmDialog(
            tr("player.room.endAsk"),
            tr("player.room.endBody"),
            tr("player.room.end"),
            onConfirm = { onIntent(Intent.End(room)) },
            onDismiss = { onIntent(Intent.AskToEnd(null)) },
            isDestructive = true,
        )
    }
}
