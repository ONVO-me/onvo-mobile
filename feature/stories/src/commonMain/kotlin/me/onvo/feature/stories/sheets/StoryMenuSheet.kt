package me.onvo.feature.stories.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.stories.Story

/** What the menu of a story knows about it. */
internal data class StoryMenuFacts(
    val isOwn: Boolean,
    val isOver: Boolean,
    val isMember: Boolean,
    val canAdd: Boolean = false,
    val canManage: Boolean = false,
    val hasPicture: Boolean = false,
    val isMuted: Boolean = false,
)

internal enum class StoryMenuAction { Add, Share, Caption, Save, Manage, Profile, Mute, Delete, Report, Block, Close }

/** What can be done with a story. A sheet instead of a menu, because the story waits as long as it is open. */
@Composable
internal fun StoryMenuSheet(
    story: Story,
    facts: StoryMenuFacts,
    onAction: (StoryMenuAction) -> Unit,
) {
    @Composable
    fun Entry(
        title: String,
        icon: OnvoIcon,
        action: StoryMenuAction,
        detail: String? = null,
        isDestructive: Boolean = false,
    ) = ActionRow(title, { onAction(action) }, detail = detail, icon = icon, isDestructive = isDestructive)

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        if (facts.isOwn && facts.canAdd) {
            GroupedSection(isRaised = true) { Entry(tr("stories.row.add"), OnvoIcon.StoryAdd, StoryMenuAction.Add) }
        }
        GroupedSection(isRaised = true) {
            // An address of a story that has ended leads nowhere, and its words can not be changed.
            if (!facts.isOver) Entry(tr("stories.viewer.share"), OnvoIcon.Share, StoryMenuAction.Share)
            if (facts.isOwn) {
                if (!facts.isOver) Entry(tr("stories.edit"), OnvoIcon.Pencil, StoryMenuAction.Caption)
                if (facts.canManage && !facts.isOver) Entry(tr("invite.manage"), OnvoIcon.People, StoryMenuAction.Manage)
                if (facts.hasPicture) Entry(tr("stories.save"), OnvoIcon.Download, StoryMenuAction.Save)
            } else {
                Entry(tr("stories.viewer.profile"), OnvoIcon.Person, StoryMenuAction.Profile)
                if (facts.isMember) {
                    if (facts.isMuted) {
                        Entry(tr("stories.mute.undo"), OnvoIcon.Bell, StoryMenuAction.Mute)
                    } else {
                        Entry(tr("stories.mute"), OnvoIcon.BellOff, StoryMenuAction.Mute, detail = tr("stories.mute.detail"))
                    }
                }
            }
        }
        if (facts.isOwn) {
            GroupedSection(isRaised = true) { Entry(tr("stories.delete"), OnvoIcon.Trash, StoryMenuAction.Delete, isDestructive = true) }
        } else {
            GroupedSection(isRaised = true) {
                // A guest is asked to sign in first.
                Entry(tr("stories.viewer.report"), OnvoIcon.Flag, StoryMenuAction.Report, isDestructive = true)
                if (facts.isMember) {
                    Entry(
                        tr("postMenu.block", "username" to story.user.username),
                        OnvoIcon.Ban,
                        StoryMenuAction.Block,
                        isDestructive = true,
                    )
                }
            }
        }
        GroupedSection(isRaised = true) { Entry(tr("stories.viewer.close"), OnvoIcon.Close, StoryMenuAction.Close) }
    }
}
