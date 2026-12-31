package me.onvo.feature.games.replies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import me.onvo.core.text.Strings
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.design.text.tr
import me.onvo.domain.games.GameComment
import me.onvo.feature.games.page.PageWords
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.report.ReportContent
import me.onvo.shared.people.report.ReportSubject

/** The questions around a comment: really delete it, and what is wrong with it. */
@Stable
internal class ReplyPrompts {
    var deleting by mutableStateOf<GameComment?>(null)
    var reporting by mutableStateOf<GameComment?>(null)
}

@Composable
internal fun rememberCommentTaps(
    prompts: ReplyPrompts,
    onCopy: (String) -> Unit,
    onIntent: (RepliesIntent) -> Unit,
    onWrite: () -> Unit,
): CommentTaps {
    val navigator = LocalNavigator.current
    return remember(prompts, onCopy, onIntent, onWrite, navigator) {
        CommentTaps(
            onIntent = onIntent,
            reply = {
                onIntent(RepliesIntent.ReplyTo(it))
                onWrite()
            },
            edit = {
                onIntent(RepliesIntent.StartEdit(it))
                onWrite()
            },
            copy = { onCopy(it.body) },
            delete = { prompts.deleting = it },
            report = { comment -> navigator.asMember(SignInReason.General) { prompts.reporting = comment } },
        )
    }
}

@Composable
internal fun ReplyPromptsHost(
    prompts: ReplyPrompts,
    game: String,
    onIntent: (RepliesIntent) -> Unit,
) {
    prompts.deleting?.let { comment ->
        ConfirmDialog(
            tr("games.replies.delete"),
            if (comment.replyCount > 0) tr("games.replies.delete.thread") else null,
            tr("games.replies.delete"),
            onConfirm = {
                prompts.deleting = null
                onIntent(RepliesIntent.Delete(comment))
            },
            onDismiss = { prompts.deleting = null },
            isDestructive = true,
        )
    }
    prompts.reporting?.let { comment ->
        OnvoSheet({ prompts.reporting = null }) {
            ReportContent(ReportSubject.GameReply(comment.id, game), onGone = { onIntent(RepliesIntent.Forget(comment)) })
        }
    }
}

/** Puts what happened to a comment into words and a touch. */
internal fun RepliesNotice.tell(
    toasts: ToastCenter,
    haptics: Haptics,
) = when (this) {
    RepliesNotice.Sent -> haptics.success()
    RepliesNotice.NotSent -> haptics.failure()
    RepliesNotice.Gone -> toasts.info(Strings.text("games.replies.gone"))
    is RepliesNotice.LikeFailed -> toasts.error(PageWords.failure(error, "games.replies.like.failed"))
    is RepliesNotice.DeleteFailed -> toasts.error(PageWords.failure(error, "games.replies.delete.failed"))
}
