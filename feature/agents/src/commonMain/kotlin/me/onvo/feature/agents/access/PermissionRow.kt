package me.onvo.feature.agents.access

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentPermission

/** One permission, and on request the single actions behind it. Without [onToggle] it is only shown. */
@Composable
internal fun PermissionRow(
    permission: AgentPermission,
    isOn: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    val language = LocalLanguage.current
    val haptics = rememberHaptics()
    var isOpen by rememberSaveable(permission.id) { mutableStateOf(false) }
    val title = permission.title.text(language)
    Column(Modifier.fillMaxWidth().animateContentSize(OnvoMotion.layout())) {
        Row(verticalAlignment = Alignment.Top) {
            val touch =
                if (onToggle == null) {
                    Modifier.semantics(mergeDescendants = true) {}
                } else {
                    Modifier.toggleable(isOn, role = Role.Checkbox) {
                        haptics.select()
                        onToggle()
                    }
                }
            Row(
                touch.weight(1f).padding(start = OnvoSpacing.lg, top = 11.dp, bottom = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                if (onToggle != null) Mark(isOn)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.text)
                    Text(permission.description.text(language), style = OnvoTheme.type.meta, color = colors.textSecondary)
                    if (permission.actions.any { it.destructive }) {
                        Row(
                            Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(OnvoIcon.Warning, label = null, size = 14.dp, tint = colors.danger)
                            Text(tr("agents.limits.destructive"), style = OnvoTheme.type.caption, color = colors.danger)
                        }
                    }
                }
            }
            if (permission.actions.isEmpty()) return@Row
            IconButton(
                if (isOpen) OnvoIcon.ChevronUp else OnvoIcon.ChevronDown,
                label = tr("agents.limits.actions") + ", " + title,
                onClick = { isOpen = !isOpen },
                modifier = Modifier.padding(top = 4.dp, end = OnvoSpacing.xs),
            )
        }
        if (isOpen) Actions(permission.actions, start = if (onToggle == null) OnvoSpacing.lg else 54.dp)
    }
}

/** An empty ring when it is off: a grey tick would read as allowed. */
@Composable
private fun Mark(isOn: Boolean) = Box(Modifier.padding(horizontal = 2.dp).size(22.dp), contentAlignment = Alignment.Center) {
    if (isOn) {
        Icon(OnvoIcon.CheckCircle, label = null, isSolid = true, size = 22.dp, tint = OnvoTheme.colors.accent)
    } else {
        Box(Modifier.size(19.dp).border(1.6.dp, OnvoTheme.colors.textTertiary, CircleShape))
    }
}

/** The names and texts of the server, which are written for developers and in English. */
@Composable
private fun Actions(
    actions: List<AgentPermission.Action>,
    start: Dp,
) {
    val colors = OnvoTheme.colors
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.fillMaxWidth().padding(start = start, end = OnvoSpacing.lg, bottom = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            for (action in actions) {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(
                        action.name,
                        style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                        color = if (action.destructive) colors.danger else colors.text,
                    )
                    Text(action.description, style = OnvoTheme.type.meta, color = colors.textSecondary)
                }
            }
        }
    }
}
