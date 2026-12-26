package me.onvo.feature.profile.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hint
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.ProfileSkin

/** How the page on the web looks. It changes nothing inside the app. */
@Composable
internal fun EditorSkins(
    skin: ProfileSkin,
    canPreview: Boolean,
    onPreview: () -> Unit,
    onChoose: (ProfileSkin) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(
            tr("editProfile.skin.title"),
            trailing = {
                OnvoButton(
                    tr("editProfile.skin.preview"),
                    onPreview,
                    icon = OnvoIcon.ArrowUpRight,
                    kind = ButtonKind.Plain,
                    size = ButtonSize.Small,
                    enabled = canPreview,
                )
            },
        )
        if (isLargeText()) {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                for (choice in ProfileSkin.entries) SkinCard(choice, choice == skin, Modifier.fillMaxWidth()) { onChoose(choice) }
            }
        } else {
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                for (choice in ProfileSkin.entries) SkinCard(choice, choice == skin, Modifier.weight(1f)) { onChoose(choice) }
            }
        }
        Hint(tr("editProfile.skin.${skin.wire}Text"))
    }
}

@Composable
private fun SkinCard(
    skin: ProfileSkin,
    isOn: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) {
    val haptics = rememberHaptics()
    val edge = if (isOn) OnvoTheme.colors.ring else Color.Transparent
    Column(
        modifier
            .pressable(
                onClick = {
                    haptics.select()
                    onChoose()
                },
                role = Role.RadioButton,
                shape = OnvoShape.xxl,
            ).semantics { selected = isOn }
            .cardSurface(OnvoShape.xxl, isRaised = true)
            .border(2.dp, edge, OnvoShape.xxl)
            .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        SkinDrawing(skin)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(tr("editProfile.skin.${skin.wire}"), Modifier.weight(1f), OnvoTheme.type.label, OnvoTheme.colors.text)
            if (isOn) {
                Icon(
                    OnvoIcon.CheckCircle,
                    null,
                    isSolid = true,
                    size = 20.dp,
                    tint = OnvoTheme.colors.ring,
                )
            } else {
                Spacer(Modifier.size(20.dp))
            }
        }
    }
}

/** The page in a few shapes: the question first, or the games. */
@Composable
private fun SkinDrawing(skin: ProfileSkin) {
    val colors = OnvoTheme.colors
    Column(
        Modifier.fillMaxWidth().height(104.dp).clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (skin == ProfileSkin.Classic) {
            Box(Modifier.size(26.dp).background(colors.textTertiary, CircleShape))
            Bar(52.dp)
            Box(Modifier.fillMaxWidth().height(30.dp).background(colors.fillPressed, OnvoShape.sm)) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .size(24.dp, 9.dp)
                        .background(colors.action, OnvoShape.pill),
                )
            }
            Box(Modifier.fillMaxWidth().height(12.dp).background(colors.fill, RoundedCornerShape(4.dp)))
        } else {
            Box(Modifier.fillMaxWidth().height(30.dp).background(colors.accentSoft, OnvoShape.sm)) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(6.dp, 9.dp)
                        .size(22.dp)
                        .background(colors.textTertiary, CircleShape),
                )
            }
            Bar(44.dp, Modifier.padding(top = 5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).height(30.dp).background(colors.action, RoundedCornerShape(6.dp)))
                Box(Modifier.weight(1f).height(30.dp).background(colors.fillPressed, RoundedCornerShape(6.dp)))
            }
        }
    }
}

@Composable
private fun Bar(
    width: Dp,
    modifier: Modifier = Modifier,
) = Box(modifier.size(width, 6.dp).background(OnvoTheme.colors.textSecondary, OnvoShape.pill))
