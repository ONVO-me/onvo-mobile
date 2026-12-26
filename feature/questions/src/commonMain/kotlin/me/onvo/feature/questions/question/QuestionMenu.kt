package me.onvo.feature.questions.question

import androidx.compose.runtime.Composable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.controls.MenuEntry
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.questions.Question

/** The same choices in the same order as on a row of the inbox. */
@Composable
internal fun questionMenu(
    question: Question,
    isCovered: Boolean,
    onHide: () -> Unit,
    onAction: (QuestionAction) -> Unit,
): ImmutableList<MenuEntry> = buildList {
    add(
        if (question.isArchived) {
            MenuEntry(tr("inbox.unarchive"), OnvoIcon.Unarchive) { onAction(QuestionAction.Unarchive) }
        } else {
            MenuEntry(tr("inbox.archive"), OnvoIcon.Archive) { onAction(QuestionAction.Archive) }
        },
    )
    if (question.isAnonymous && question.hint != null && !isCovered) {
        add(MenuEntry(tr("inbox.senderInfo.title"), OnvoIcon.MapPin) { onAction(QuestionAction.Hints) })
    }
    if (question.isFlagged && !isCovered) add(MenuEntry(tr("inbox.question.hide"), OnvoIcon.EyeOff, onClick = onHide))
    val person = question.author
    when {
        question.isAnonymous && question.isSenderBlocked ->
            add(MenuEntry(tr("inbox.unblock"), OnvoIcon.Ban, startsSection = true) { onAction(QuestionAction.UnblockSender) })
        question.canBlockSender ->
            add(
                MenuEntry(tr("inbox.block"), OnvoIcon.Ban, isDestructive = true, startsSection = true) {
                    onAction(QuestionAction.BlockSender)
                },
            )
        !question.isAnonymous && person != null ->
            add(
                MenuEntry(tr("postMenu.block", "username" to person.username), OnvoIcon.Ban, isDestructive = true, startsSection = true) {
                    onAction(QuestionAction.BlockPerson)
                },
            )
    }
    add(MenuEntry(tr("inbox.report"), OnvoIcon.Flag, isDestructive = true) { onAction(QuestionAction.Report) })
    add(MenuEntry(tr("inbox.delete"), OnvoIcon.Trash, isDestructive = true) { onAction(QuestionAction.Delete) })
}.toImmutableList()
