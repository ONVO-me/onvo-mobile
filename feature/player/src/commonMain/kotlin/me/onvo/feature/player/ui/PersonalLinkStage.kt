package me.onvo.feature.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PersonalLinkDesk
import me.onvo.play.contract.PersonalLinkPort

/**
 * Interactive game personal-link overlay (`PersonalLinkStage.swift`):
 * - Floating bottom pill: "Share" for the link owner (`manage`), "Create yours" for a visitor (`participate`).
 * - Confirmation dialog before creating a link or submitting a response.
 * - Reload prompt when a newer build was published (409 conflict).
 * - Automatically opens the system share sheet right after a new link is created.
 */
@Composable
internal fun BoxScope.PersonalLinkStage(
    state: PlayerState,
    safeBottomDp: Float,
    onIntent: (PlayerIntent) -> Unit,
) {
    val link = state.session.link ?: return
    val haptics = rememberHaptics()

    LaunchedEffect(link.madeAtMs) {
        if (link.madeAtMs != null) {
            haptics.success()
            onIntent(PlayerIntent.SharePersonalLink)
            onIntent(PlayerIntent.LinkShared)
        }
    }

    if (state.isRunning && link.role != PersonalLinkPort.Role.Setup) {
        val isMine = link.role == PersonalLinkPort.Role.Manage
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (maxOf(safeBottomDp, 12f) + 6f).dp)
                    .pressable(
                        onClick = {
                            haptics.tap()
                            if (isMine) {
                                onIntent(PlayerIntent.SharePersonalLink)
                            } else {
                                onIntent(PlayerIntent.OpenNewPersonalLink)
                            }
                        },
                        shape = OnvoShape.pill,
                    )
                    .background(Color.Black.copy(alpha = 0.55f), OnvoShape.pill)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), OnvoShape.pill)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (isMine) OnvoIcon.Share else OnvoIcon.Plus, null, size = 17.dp, tint = Color.White)
            Text(
                text = tr(if (isMine) "inbox.link.share" else "links.action.create"),
                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }

    link.question?.let { question ->
        val isCreate = question.kind == PersonalLinkDesk.Question.Kind.Create
        val title = tr(if (isCreate) "links.ask.create.title" else "links.ask.send.title")
        val confirm = tr(if (isCreate) "links.ask.create.action" else "links.ask.send.action")
        val message =
            if (!isCreate) {
                tr("links.ask.send.body")
            } else {
                val audience =
                    tr(if (state.game?.allowsGuests == true) "links.ask.create.guests" else "links.ask.create.members")
                listOfNotNull(question.title?.let { "“$it”" }, audience).joinToString("\n\n")
            }
        OnvoDialog(onDismiss = { onIntent(PlayerIntent.DecideLink(false)) }, label = title) {
            Text(title, style = OnvoTheme.type.title2, modifier = Modifier.semantics { heading() })
            Text(message, style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
            Row(
                Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                OnvoButton(
                    title = tr("common.cancel"),
                    onClick = { onIntent(PlayerIntent.DecideLink(false)) },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.Secondary,
                    fullWidth = true,
                )
                OnvoButton(
                    title = confirm,
                    onClick = { onIntent(PlayerIntent.DecideLink(true)) },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.Primary,
                    fullWidth = true,
                )
            }
        }
    }

    if (link.isOutdated) {
        ConfirmDialog(
            title = tr("player.load.reload"),
            message = tr("player.error.conflict"),
            confirmTitle = tr("player.load.reload"),
            onConfirm = { onIntent(PlayerIntent.ReloadPersonalLink) },
            onDismiss = { onIntent(PlayerIntent.DismissLinkOutdated) },
        )
    }
}
