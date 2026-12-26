package me.onvo.feature.profile.edit

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.brand.SocialMark
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.LinkType
import me.onvo.feature.profile.edit.EditProfileContract.Intent

/** One address for each network, in the order of the profile. */
@Composable
internal fun EditorLinks(
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
) {
    // Links of a kind this version does not know stay stored and are not shown.
    val shown = draft.links.filter { it.kind != null }
    val unused = draft.unusedLinks
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(
            tr("settings.profileForm.links"),
            subtitle = if (shown.isEmpty()) tr("editProfile.links.empty") else null,
        )
        shown.forEachIndexed { index, link ->
            val kind = link.kind ?: return@forEachIndexed
            key(link.key) { LinkRow(link, kind, index > 0, index < shown.lastIndex, onIntent) }
        }
        if (unused.isEmpty()) {
            Hint(tr("editProfile.links.full"))
        } else {
            var isAdding by remember { mutableStateOf(false) }
            Box {
                OnvoButton(tr("settings.profileForm.addLink"), { isAdding = true }, icon = OnvoIcon.Plus, kind = ButtonKind.Secondary)
                OnvoMenu(isAdding, { isAdding = false }, unused.map { MenuEntry(it.label) { onIntent(Intent.AddLink(it)) } })
            }
        }
    }
}

@Composable
private fun LinkRow(
    link: ProfileDraft.Link,
    kind: LinkType,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onIntent: (Intent) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(OnvoTheme.colors.fill, OnvoShape.xl)
                .heightIn(min = 52.dp)
                .padding(start = OnvoSpacing.lg, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SocialMark(kind.wire, size = 20.dp, tint = OnvoTheme.colors.text)
            BasicTextField(
                value = link.url,
                onValueChange = { onIntent(Intent.ChangeLink(link.key, it)) },
                modifier = Modifier.weight(1f).padding(vertical = 14.dp).semantics { contentDescription = kind.label },
                textStyle = OnvoTheme.type.body.copy(color = OnvoTheme.colors.text, textDirection = TextDirection.Ltr),
                keyboardOptions =
                    KeyboardOptions(
                        KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = if (kind.prefix.startsWith("mailto")) KeyboardType.Email else KeyboardType.Uri,
                    ),
                singleLine = true,
                cursorBrush = SolidColor(OnvoTheme.colors.accent),
            )
            Box {
                IconButton(OnvoIcon.More, "${tr("share.more")}, ${kind.label}", { isOpen = true }, tint = OnvoTheme.colors.textSecondary)
                OnvoMenu(
                    isOpen,
                    { isOpen = false },
                    listOf(
                        MenuEntry(tr("editProfile.links.up"), OnvoIcon.ArrowUp, isEnabled = canMoveUp) {
                            onIntent(Intent.MoveLink(link.key, -1))
                        },
                        MenuEntry(tr("editProfile.links.down"), OnvoIcon.ArrowDown, isEnabled = canMoveDown) {
                            onIntent(Intent.MoveLink(link.key, 1))
                        },
                        MenuEntry(tr("settings.profileForm.removeLink"), OnvoIcon.Trash, isDestructive = true, startsSection = true) {
                            onIntent(Intent.RemoveLink(link.key))
                        },
                    ),
                )
            }
        }
        if (link.isInvalid) Hint(tr("editProfile.link.invalid"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
    }
}
