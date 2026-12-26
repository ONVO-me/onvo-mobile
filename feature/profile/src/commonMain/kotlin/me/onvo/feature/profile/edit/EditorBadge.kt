package me.onvo.feature.profile.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeMeaning
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.badges.MemberName
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.profile.edit.EditProfileContract.Intent

private val artworks =
    listOf(BadgeArtwork.Creator, BadgeArtwork.Arcade, BadgeArtwork.Crown, BadgeArtwork.Play, BadgeArtwork.Plus)

/** The seal next to a Creator's name. */
@Composable
internal fun EditorBadge(
    draft: ProfileDraft,
    avatarUrl: String?,
    onIntent: (Intent) -> Unit,
) {
    val chosen = BadgeArtwork.of(draft.creatorBadge) ?: BadgeArtwork.Creator
    val name = draft.displayName.ifBlank { draft.username }
    val tiles: @Composable (Modifier, Boolean) -> Unit = { modifier, isRow ->
        for (art in artworks) Tile(art, art == chosen, isRow, modifier) { onIntent(Intent.Badge(art.wireName)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("badge.picker.title"), subtitle = tr("badge.picker.text"))
        // As it looks in every list.
        Row(
            Modifier
                .background(OnvoTheme.colors.fill, OnvoShape.pill)
                .padding(start = OnvoSpacing.sm, end = OnvoSpacing.lg)
                .padding(vertical = OnvoSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(avatarUrl, name, size = 40.dp)
            MemberName(name, listOf(BadgeMark(chosen, BadgeMeaning.Creator)))
        }
        // Five equal tiles, or a list when the words need the width.
        if (LocalDensity.current.fontScale > 1.2f) {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) { tiles(Modifier.fillMaxWidth(), true) }
        } else {
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { tiles(Modifier.weight(1f), false) }
        }
    }
}

@Composable
private fun Tile(
    art: BadgeArtwork,
    isOn: Boolean,
    isRow: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) {
    val haptics = rememberHaptics()
    val colors = OnvoTheme.colors
    val title =
        tr(
            when (art) {
                BadgeArtwork.Creator -> "badge.picker.creator"
                BadgeArtwork.Plus -> "badge.picker.plus"
                else -> BadgeMeaning.valueOf(art.name).key
            },
        )
    val shell =
        modifier
            .pressable(
                onClick = {
                    haptics.select()
                    onChoose()
                },
                role = Role.RadioButton,
            ).semantics { selected = isOn }
            .background(if (isOn) colors.accentSoft else colors.fill, OnvoShape.lg)
            .border(1.5.dp, if (isOn) colors.ring else Color.Transparent, OnvoShape.lg)
    val ink = if (isOn) colors.text else colors.textSecondary
    if (isRow) {
        Row(
            shell.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BadgeSeal(art, size = 32.dp)
            Label(title, style = OnvoTheme.type.callout, color = ink)
        }
    } else {
        Column(
            shell.padding(horizontal = 4.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BadgeSeal(art, size = 32.dp)
            Label(title, style = OnvoTheme.type.caption, color = ink)
        }
    }
}
