package me.onvo.design.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.CountBadge
import me.onvo.design.controls.Spinner
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.opticallyCentered
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * A titled card of rows for settings and forms.
 *
 *     GroupedSection(title = tr("settings.account"), footer = tr("settings.account.note")) {
 *         ActionRow(tr("settings.sessions"), onClick = open, icon = OnvoIcon.Computer, accessory = RowAccessory.Chevron)
 *         ToggleRow(tr("settings.private"), isOn = state.isPrivate, onChange = change, icon = OnvoIcon.Lock)
 *     }
 *
 * [isRaised] is for sections on a sheet.
 */
@Composable
fun GroupedSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    isRaised: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        Column(Modifier.fillMaxWidth().cardSurface(isRaised = isRaised).padding(vertical = 6.dp)) {
            if (title != null) {
                Text(
                    title,
                    Modifier
                        .padding(horizontal = OnvoSpacing.lg)
                        .padding(top = OnvoSpacing.md, bottom = OnvoSpacing.xs)
                        .semantics { heading() },
                    style = OnvoTheme.type.headline,
                    color = colors.text,
                )
            }
            content()
        }
        if (footer != null) {
            Text(
                footer,
                Modifier.padding(horizontal = OnvoSpacing.lg),
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
            )
        }
    }
}

/** The mark at the end of a row that says what a tap does. */
enum class RowAccessory {
    None,

    /** Opens another page in the app. */
    Chevron,

    /** Leaves the app. */
    External,

    /** The chosen row of a list. */
    Check,
    Loading,
}

/**
 * The content of one row: icon, title, a line of detail, a value and an ending. It does not react
 * to touch: use [ActionRow] or [ToggleRow] for that, or [pressableRow] around it.
 *
 * [leading] takes the place of the icon, for a picture. [trailing] stands before the accessory.
 */
@Composable
fun OnvoRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: OnvoIcon? = null,
    value: String? = null,
    badge: Int = 0,
    isDestructive: Boolean = false,
    accessory: RowAccessory = RowAccessory.None,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    val ink = if (isDestructive) colors.danger else colors.text
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
        } else if (icon != null) {
            Box(Modifier.widthIn(min = 26.dp), Alignment.Center) { Icon(icon, null, size = 22.dp.besideText(), tint = ink) }
        }
        RowTexts(title, detail, value, ink, Modifier.weight(1f))
        if (badge > 0) CountBadge(badge, Modifier.semantics { contentDescription = badge.toString() })
        trailing?.invoke()
        RowEnding(accessory)
    }
}

/** The value moves below the title when large text leaves no room beside it. */
@Composable
private fun RowTexts(
    title: String,
    detail: String?,
    value: String?,
    ink: Color,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val words = @Composable { place: Modifier ->
        Column(place, Arrangement.spacedBy(2.dp)) {
            // With a second line below, a lifted title would stand too far away from it.
            val lift = if (detail == null) Modifier.opticallyCentered(type.callout, title) else Modifier
            Text(title, lift, style = type.callout, color = ink)
            if (detail != null) Text(detail, style = type.meta, color = colors.textSecondary)
        }
    }
    when {
        value == null -> words(modifier)
        isLargeText() ->
            Column(modifier, Arrangement.spacedBy(2.dp)) {
                words(Modifier)
                Text(value, style = type.callout, color = colors.textSecondary)
            }
        else ->
            Row(modifier, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
                words(Modifier.weight(1f))
                Text(
                    value,
                    Modifier.widthIn(max = 180.dp).opticallyCentered(type.callout, value),
                    style = type.callout,
                    color = colors.textSecondary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
    }
}

@Composable
private fun RowEnding(accessory: RowAccessory) {
    val colors = OnvoTheme.colors
    when (accessory) {
        RowAccessory.None -> Unit
        RowAccessory.Chevron -> Icon(OnvoIcon.ChevronRight, null, size = 18.dp.besideText(), tint = colors.textTertiary)
        RowAccessory.External -> Icon(OnvoIcon.ArrowUpRight, null, size = 18.dp.besideText(), tint = colors.textTertiary)
        RowAccessory.Check -> Icon(OnvoIcon.Check, null, size = 20.dp.besideText(), tint = colors.accent)
        RowAccessory.Loading -> {
            val label = tr("common.loading")
            Spinner(Modifier.semantics { contentDescription = label }, size = 18.dp, color = colors.textSecondary)
        }
    }
}

/** A row that does something when tapped. While [isLoading] it shows a spinner and ignores taps. */
@Composable
fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: OnvoIcon? = null,
    value: String? = null,
    badge: Int = 0,
    isDestructive: Boolean = false,
    accessory: RowAccessory = RowAccessory.None,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    OnvoRow(
        title,
        modifier
            .pressableRow(enabled = enabled && !isLoading, onLongClick = onLongClick, onClick = onClick)
            .semantics { if (accessory == RowAccessory.Check) selected = true },
        detail,
        icon,
        value,
        badge,
        isDestructive,
        if (isLoading) RowAccessory.Loading else accessory,
        enabled,
        leading,
        trailing,
    )
}

/** A row with a switch. The whole row can be tapped, and TalkBack reads it as one switch. */
@Composable
fun ToggleRow(
    title: String,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: OnvoIcon? = null,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val change = { value: Boolean ->
        haptics.tap()
        onChange(value)
    }
    OnvoRow(
        title,
        modifier.toggleable(isOn, source, RowIndication, enabled, Role.Switch, change),
        detail,
        icon,
        enabled = enabled,
        // The row is already faded as a whole.
        trailing = { SwitchTrack(isOn, { if (enabled) change(it) }, source, enabled = true) },
    )
}
