package me.onvo.feature.settings.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.MemberName
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Hairline
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership
import me.onvo.shared.people.toBadge

/** Who this is, and the address to give away. The one card of the page that is about a person. */
@Composable
internal fun SettingsHero(
    state: SettingsHomeState,
    actions: SettingsHomeActions,
    address: String,
) {
    Column(Modifier.fillMaxWidth().cardSurface()) {
        val open = Modifier.fillMaxWidth().pressableRow(actionLabel = tr("profile.editShort"), onClick = actions.onEditProfile)
        if (isLargeText()) {
            // Next to the picture a long name would break in the middle of its words.
            Column(open.padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.md)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Avatar(state.avatarUrl, state.name, size = 68.dp, isBusiness = state.account?.isBusiness ?: state.user?.isBusiness ?: false)
                    Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
                }
                Person(state)
            }
        } else {
            Row(open.padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.lg), Alignment.CenterVertically) {
                Avatar(state.avatarUrl, state.name, size = 68.dp, isBusiness = state.account?.isBusiness ?: state.user?.isBusiness ?: false)
                Person(state, Modifier.weight(1f))
                Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
            }
        }
        Hairline(Modifier.padding(horizontal = OnvoSpacing.lg))
        if (state.username != null) {
            AddressRow(address, actions)
        } else {
            ActionRow(
                title = tr("mylink.chooseUsername"),
                onClick = actions.onChooseUsername,
                detail = tr("mylink.noUsername"),
                icon = OnvoIcon.Link,
                accessory = RowAccessory.Chevron,
            )
        }
    }
}

@Composable
private fun Person(
    state: SettingsHomeState,
    modifier: Modifier = Modifier,
) {
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        MemberName(
            name = state.name,
            isVerified = state.isVerified,
            membershipBadge =
                state.account?.membershipBadge
                    ?: state.user?.membershipBadge
                    ?: when (state.plan) {
                        Membership.Creator -> "creator"
                        Membership.Plus -> "plus"
                        null -> null
                    },
            creatorBadge = state.account?.creatorBadge ?: state.user?.creatorBadge,
            badges = state.account?.badges ?: state.user?.badges.orEmpty(),
            isBusiness = state.account?.isBusiness ?: state.user?.isBusiness ?: false,
            affiliation = (state.account?.affiliation ?: state.user?.affiliation)?.toBadge(),
            style = OnvoTheme.type.title2,
            wraps = true,
        )
        state.username?.let {
            Text(
                text = OnvoFormat.leftToRight("@$it"),
                style = OnvoTheme.type.callout,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        Text(
            text = tr("profile.editShort"),
            modifier = Modifier.padding(top = 3.dp),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.accent,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AddressRow(
    address: String,
    actions: SettingsHomeActions,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = OnvoSpacing.lg, end = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.xs),
        Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .pressable(actions.onOpenLink, tr("mylink.title"))
                .heightIn(min = 48.dp),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Link, null, size = 20.dp, tint = OnvoTheme.colors.accent)
            Text(
                text = OnvoFormat.leftToRight(address.substringAfter("://")),
                style = OnvoTheme.type.callout,
                color = OnvoTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        CopyButton(actions.onCopyLink)
        IconButton(OnvoIcon.QrCode, tr("mylink.qr"), actions.onOpenLink, surface = IconButtonSurface.Fill)
    }
}

/** Shows a check for a moment, without a message that covers the page. */
@Composable
private fun CopyButton(onCopy: () -> Unit) {
    val haptics = rememberHaptics()
    var copies by remember { mutableIntStateOf(0) }
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        delay(2_000)
        isCopied = false
    }
    IconButton(
        icon = if (isCopied) OnvoIcon.Check else OnvoIcon.Copy,
        label = tr(if (isCopied) "mylink.copied" else "share.copyLink"),
        onClick = {
            onCopy()
            haptics.success()
            isCopied = true
            copies++
        },
        modifier = Modifier.semantics { if (isCopied) liveRegion = LiveRegionMode.Polite },
        surface = IconButtonSurface.Fill,
    )
}
