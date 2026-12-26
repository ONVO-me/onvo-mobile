package me.onvo.feature.membership.badge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeMeaning
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.badges.MemberName
import me.onvo.design.components.Card
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.membership.plan.BadgeChoice

/** What the server accepts, in the order of the other apps. */
private val options = listOf(BadgeArtwork.Creator, BadgeArtwork.Arcade, BadgeArtwork.Crown, BadgeArtwork.Play, BadgeArtwork.Plus)

private val BadgeArtwork.nameKey: String
    get() =
        when (this) {
            BadgeArtwork.Creator -> "badge.picker.creator"
            BadgeArtwork.Plus -> "badge.picker.plus"
            BadgeArtwork.Arcade -> "badge.arcade"
            BadgeArtwork.Crown -> "badge.crown"
            BadgeArtwork.Play -> "badge.play"
            BadgeArtwork.Onvo -> "badge.onvo"
        }

/** The artwork next to a Creator's name. A tap saves it. */
@Composable
internal fun BadgePicker(
    me: Author?,
    badge: BadgeChoice,
    onChoose: (BadgeArtwork) -> Unit,
    isRaised: Boolean,
) {
    val colors = OnvoTheme.colors
    Card(isRaised = isRaised, spacing = OnvoSpacing.lg) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr("badge.picker.title"), Modifier.semantics { heading() }, style = OnvoTheme.type.title2, color = colors.text)
            Text(tr("badge.picker.text"), style = OnvoTheme.type.meta, color = colors.textSecondary)
        }
        if (me != null) {
            // As it looks in every list.
            Row(
                Modifier
                    .background(colors.fill, OnvoShape.pill)
                    .padding(start = OnvoSpacing.sm, top = OnvoSpacing.sm, bottom = OnvoSpacing.sm, end = OnvoSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(me.avatarUrl, me.name, size = 40.dp)
                MemberName(me.name, persistentListOf(BadgeMark(badge.chosen, BadgeMeaning.Creator)))
            }
        }
        val isList = isLargeText()
        val tiles = @Composable { place: Modifier ->
            for (art in options) Tile(art, art == badge.chosen, isList, badge.isLoaded, { onChoose(art) }, place)
        }
        // Five equal tiles, or a list when the words need the width.
        if (isList) {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) { tiles(Modifier.fillMaxWidth()) }
        } else {
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { tiles(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Tile(
    art: BadgeArtwork,
    isOn: Boolean,
    isRow: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val haptics = rememberHaptics()
    val name = @Composable {
        Text(
            tr(art.nameKey),
            style = (if (isRow) OnvoTheme.type.callout else OnvoTheme.type.caption).copy(fontWeight = FontWeight.SemiBold),
            color = if (isOn) colors.text else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Box(
        modifier
            .pressable(
                {
                    haptics.select()
                    onClick()
                },
                role = Role.RadioButton,
                enabled = enabled,
            ).semantics { selected = isOn }
            .alpha(if (enabled) 1f else 0.42f)
            .background(if (isOn) colors.accentSoft else colors.fill, OnvoShape.lg)
            .border(1.5.dp, if (isOn) colors.ring else Color.Transparent, OnvoShape.lg),
    ) {
        if (isRow) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgeSeal(art, size = 32.dp)
                name()
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                BadgeSeal(art, size = 32.dp)
                name()
            }
        }
        if (isOn) {
            Icon(
                OnvoIcon.Check,
                label = null,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                size = 13.dp,
                tint = colors.accent,
            )
        }
    }
}
