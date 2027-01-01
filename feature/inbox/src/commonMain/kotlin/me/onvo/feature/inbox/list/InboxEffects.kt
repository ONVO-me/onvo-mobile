package me.onvo.feature.inbox.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.text
import me.onvo.core.text.Strings
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.Toast
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.chats.GroupLeaving
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** Carries out what rows ask of the app: pages to open, and words about what happened. */
@Composable
internal fun InboxRowEffects(
    effects: Flow<InboxRowEffect>,
    onIntent: (InboxRowIntent) -> Unit,
) {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language by rememberUpdatedState(LocalLanguage.current)
    val act by rememberUpdatedState(onIntent)
    LaunchedEffect(effects) {
        fun text(
            key: String,
            vararg values: Pair<String, Any>,
        ) = Strings.text(key, language, values.toMap())

        fun undo(intent: InboxRowIntent) = Toast.Action(text("inbox.question.undo")) { act(intent) }

        effects.collect { effect ->
            when (effect) {
                is InboxRowEffect.OpenDirect -> navigator.choose(Route.Direct(effect.handle))
                is InboxRowEffect.OpenGroup -> navigator.choose(Route.Group(effect.id))
                is InboxRowEffect.OpenQuestion -> navigator.choose(Route.Question(effect.id))
                InboxRowEffect.OpenPlans -> navigator.present(Sheet.Membership(topic = MembershipTopic.Messages))
                InboxRowEffect.OpenRestorePlans -> navigator.present(Sheet.Membership(topic = MembershipTopic.Restore))
                InboxRowEffect.Restored -> {
                    haptics.play(Haptic.Success)
                    toasts.success(text("inbox.restored"))
                }
                is InboxRowEffect.Archived -> {
                    haptics.play(Haptic.Success)
                    toasts.success(text("inbox.question.archived"), undo(InboxRowIntent.SetArchived(effect.question, archived = false)))
                }
                is InboxRowEffect.Muted ->
                    toasts.info(
                        text(if (effect.muted) "inbox.chat.muted" else "inbox.chat.unmuted"),
                        undo(InboxRowIntent.SetMuted(effect.entry, !effect.muted)),
                    )
                is InboxRowEffect.SenderBlocked ->
                    toasts.success(text(if (effect.blocked) "questions.sender.blocked" else "inbox.unmuted"))
                is InboxRowEffect.PersonBlocked -> toasts.success(text("inbox.person.blocked", "username" to effect.username))
                InboxRowEffect.Unsent -> toasts.success(text("sent.unsent"))
                is InboxRowEffect.Refused -> {
                    haptics.play(Haptic.Failure)
                    toasts.error(effect.error.text())
                }
            }
        }
    }
}

/** The question before something that can not be taken back. */
@Composable
internal fun InboxConfirmationDialog(
    about: InboxConfirmation?,
    onIntent: (InboxRowIntent) -> Unit,
) {
    if (about == null) return
    val title: String
    val message: String
    val confirm: String
    when (about) {
        is InboxConfirmation.Delete -> {
            title = tr("confirm.deleteQuestionTitle")
            message = tr("confirm.deleteQuestionBody")
            confirm = tr("inbox.delete")
        }
        is InboxConfirmation.Unsend -> {
            title = tr("sent.unsendTitle")
            message = tr("sent.unsendBody")
            confirm = tr("sent.unsend")
        }
        is InboxConfirmation.Leave -> {
            title = tr("inbox.group.leave")
            message = leavingText(about.meaning)
            confirm = tr("inbox.group.leave")
        }
        is InboxConfirmation.Block -> {
            title = tr("confirm.blockTitle", "username" to about.person.username)
            message = tr("confirm.blockBody")
            confirm = tr("confirm.block")
        }
        is InboxConfirmation.DeleteDirect -> {
            title = tr("inbox.row.deleteTitle")
            message = tr("inbox.row.deleteText", "name" to about.person.name)
            confirm = tr("confirm.delete")
        }
        is InboxConfirmation.Restore -> {
            title = tr("inbox.restore.title")
            message = tr("inbox.restore.text")
            confirm = tr("inbox.restore")
        }
    }
    ConfirmDialog(
        title = title,
        message = message,
        confirmTitle = confirm,
        onConfirm = { onIntent(InboxRowIntent.Confirm) },
        onDismiss = { onIntent(InboxRowIntent.Cancel) },
        isDestructive = about !is InboxConfirmation.Restore,
    )
}

/** What leaving means for the group. */
@Composable
internal fun leavingText(meaning: GroupLeaving): String = tr(
    when (meaning) {
        GroupLeaving.Member -> "inbox.group.leaveText"
        GroupLeaving.Owner -> "inbox.group.leaveOwner"
        GroupLeaving.Last -> "inbox.group.leaveLast"
    },
)
