package me.onvo.feature.profile.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.Chip
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.posts.Category
import me.onvo.feature.profile.edit.EditProfileContract.Intent

/** Up to twelve topics that shape the feed, collapsed by default inside a card. */
@Composable
internal fun EditorInterests(
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
) {
    val haptics = rememberHaptics()
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val chevronAngle by animateFloatAsState(if (isOpen) 180f else 0f, OnvoTheme.motion.control())
    val summary =
        if (draft.interests.isEmpty()) {
            tr("settings.profileForm.interestsDescription")
        } else {
            draft.interests.map { topicTitle(it) }.joinToString(", ")
        }
    Column(Modifier.fillMaxWidth().cardSurface(isRaised = true)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(onClick = { isOpen = !isOpen }, shape = OnvoShape.card)
                .padding(horizontal = OnvoSpacing.lg, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tr("settings.profileForm.interests"),
                    color = OnvoTheme.colors.text,
                    style = OnvoTheme.type.headline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    summary,
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CharacterCount(draft.interests.size, ProfileUpdate.MAX_INTERESTS)
            Icon(
                OnvoIcon.ChevronDown,
                null,
                modifier = Modifier.rotate(chevronAngle),
                size = 16.dp,
                tint = OnvoTheme.colors.textTertiary,
            )
        }
        AnimatedVisibility(isOpen) {
            FlowLayout(
                Modifier
                    .fillMaxWidth()
                    .padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = OnvoSpacing.lg),
                spacing = OnvoSpacing.sm,
                lineSpacing = 0.dp,
            ) {
                for (topic in ProfileDraft.topics(draft.interests)) {
                    val isOn = topic in draft.interests
                    Chip(
                        topicTitle(topic),
                        onClick = {
                            haptics.select()
                            onIntent(Intent.Interest(topic))
                        },
                        isOn = isOn,
                        enabled = isOn || draft.canAddInterest,
                    )
                }
            }
        }
    }
}

/** A topic that is newer than this version has no text of ours. */
@Composable
private fun topicTitle(topic: String): String = if (Category.entries.any { it.slug == topic }) {
    tr("topic.$topic")
} else {
    topic.replace('_', ' ').replaceFirstChar(Char::uppercase)
}
