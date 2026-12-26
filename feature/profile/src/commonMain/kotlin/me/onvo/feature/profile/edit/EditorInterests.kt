package me.onvo.feature.profile.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.Chip
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.SectionHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.posts.Category
import me.onvo.feature.profile.edit.EditProfileContract.Intent

/** Up to twelve topics that shape the feed. */
@Composable
internal fun EditorInterests(
    draft: ProfileDraft,
    onIntent: (Intent) -> Unit,
) {
    val haptics = rememberHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        SectionHeader(
            tr("settings.profileForm.interests"),
            subtitle = tr("settings.profileForm.interestsDescription"),
            trailing = { CharacterCount(draft.interests.size, ProfileUpdate.MAX_INTERESTS) },
        )
        FlowLayout(spacing = OnvoSpacing.sm, lineSpacing = 0.dp) {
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

/** A topic that is newer than this version has no text of ours. */
@Composable
private fun topicTitle(topic: String): String = if (Category.entries.any { it.slug == topic }) {
    tr("topic.$topic")
} else {
    topic.replace('_', ' ').replaceFirstChar(Char::uppercase)
}
