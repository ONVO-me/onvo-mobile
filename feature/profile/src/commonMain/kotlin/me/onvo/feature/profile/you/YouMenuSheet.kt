package me.onvo.feature.profile.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.membership.Membership

/** The whole menu of the account. */
@Composable
internal fun YouMenuSheet(
    plan: Membership?,
    unread: Int,
    isInRoom: Boolean,
    onOpen: (YouPlace) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss) {
    SheetHeader(tr("you.menu"))
    YouMenu(plan, unread, isInRoom, onOpen, onSignOut)
}

@Composable
internal fun YouMenu(
    plan: Membership?,
    unread: Int,
    isInRoom: Boolean,
    onOpen: (YouPlace) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isLeaving by remember { mutableStateOf(false) }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        for (places in listOf(YouPlace.account, YouPlace.collected, YouPlace.about)) {
            GroupedSection(isRaised = true) {
                for (place in places) {
                    ActionRow(
                        title = tr(place.title),
                        onClick = { onOpen(place) },
                        icon = place.icon,
                        value = plan?.takeIf { place == YouPlace.Membership }?.let { tr("membership.plan.${it.name.lowercase()}") },
                        badge = if (place == YouPlace.Notifications) unread else 0,
                        accessory = RowAccessory.Chevron,
                    )
                }
            }
        }
        GroupedSection(isRaised = true) {
            ActionRow(tr("shell.signOut"), { isLeaving = true }, icon = OnvoIcon.SignOut, isDestructive = true)
        }
    }
    if (isLeaving) {
        ConfirmDialog(
            title = tr("settings.signOut.title"),
            message = tr(if (isInRoom) "settings.signOut.roomText" else "settings.signOut.text"),
            confirmTitle = tr("shell.signOut"),
            onConfirm = onSignOut,
            onDismiss = { isLeaving = false },
            isDestructive = true,
        )
    }
}
