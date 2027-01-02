package me.onvo.feature.questions.question

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.onvo.core.text.Strings
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.Toast
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.domain.notifications.SystemAlerts
import me.onvo.domain.questions.Question
import me.onvo.feature.questions.QuestionDesk
import me.onvo.feature.questions.QuestionOutcome
import me.onvo.feature.questions.answer.AnswerSheet
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.Sheet
import me.onvo.shared.people.handle
import me.onvo.shared.people.rememberPeopleActions
import me.onvo.shared.people.toSharePerson
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What asks before it happens. */
private enum class Asks { Delete, Unsend, BlockSender, BlockPerson }

@Composable
fun QuestionRoot(messageId: String) {
    val model = koinViewModel<QuestionViewModel>(key = "question-$messageId") { parametersOf(messageId) }
    val state by model.state.collectAsStateWithLifecycle()
    val desk = koinInject<QuestionDesk>()
    val alerts = koinInject<SystemAlerts>()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val people = rememberPeopleActions()
    var isAnswering by rememberSaveable { mutableStateOf(false) }
    var showsHints by rememberSaveable { mutableStateOf(false) }
    var asks by rememberSaveable { mutableStateOf<Asks?>(null) }
    val question = state.question
    val tell = { outcome: QuestionOutcome -> toasts.tell(outcome, desk) }

    ReadingEffect(question?.id) {
        model.onIntent(QuestionIntent.Looked)
        alerts.questionRead(messageId)
    }

    QuestionScreen(
        state = state,
        onIntent = model::onIntent,
        onAction = { action ->
            when (action) {
                QuestionAction.Back -> navigator.back()
                QuestionAction.Answer -> isAnswering = true
                QuestionAction.Hints -> {
                    model.onIntent(QuestionIntent.OpenHints)
                    showsHints = true
                }
                QuestionAction.Archive, QuestionAction.Unarchive -> {
                    navigator.back()
                    desk.setArchived(messageId, action == QuestionAction.Archive, tell)
                }
                QuestionAction.BlockSender -> asks = Asks.BlockSender
                QuestionAction.UnblockSender -> desk.setSenderBlocked(messageId, false, tell)
                QuestionAction.BlockPerson -> asks = Asks.BlockPerson
                QuestionAction.Delete -> {
                    haptics.warning()
                    asks = Asks.Delete
                }
                QuestionAction.Unsend -> asks = Asks.Unsend
                QuestionAction.Report -> navigator.present(Sheet.Report(ReportKind.Message, messageId))
                QuestionAction.SeePlans -> navigator.openPlans()
                else -> question?.let { navigator.follow(action, it, state) }
            }
        },
        onLink = navigator::openUrl,
        onMention = { navigator.open(Route.Profile(it)) },
    )

    if (isAnswering) {
        AnswerSheet(
            questionId = messageId,
            isCovered = state.isCovered,
            onDismiss = { isAnswering = false },
            onPublished = { post ->
                isAnswering = false
                // Back to the inbox; sharing the answer comes next.
                navigator.back()
                desk.afterAnswerPublished(
                    postId = post,
                    onShare = { item -> navigator.present(Sheet.Share(item)) },
                    onFallback = {
                        toasts.success(
                            Strings.text("inbox.published"),
                            Toast.Action(Strings.text("inbox.question.viewPost")) { navigator.open(Route.Thread(post)) },
                        )
                    },
                )
            },
            onGone = {
                isAnswering = false
                navigator.back()
            },
            onPlans = navigator::openPlans,
        )
    }
    if (showsHints && question != null) {
        SenderHintsSheet(question, state.place, onDismiss = { showsHints = false }) {
            showsHints = false
            navigator.openPlans()
        }
    }
    asks?.let { what ->
        Confirmation(what, question, onDismiss = { asks = null }) {
            when (what) {
                Asks.Delete -> {
                    navigator.back()
                    desk.delete(messageId, tell)
                }
                Asks.Unsend -> {
                    navigator.back()
                    desk.unsend(messageId, tell)
                }
                Asks.BlockSender -> desk.setSenderBlocked(messageId, true, tell)
                Asks.BlockPerson -> question?.author?.let { people.setBlocked(it, true) }
            }
        }
    }
}

/** A question counts as seen when somebody looked at it, not when a push flashed by. */
@Composable
private fun ReadingEffect(
    id: String?,
    onRead: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id, lifecycle) {
        if (id == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(500)
            onRead()
        }
    }
}

private fun Navigator.openPlans() = present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Messages))

private fun Navigator.follow(
    action: QuestionAction,
    question: Question,
    state: QuestionState,
) {
    val person = question.author
    when (action) {
        QuestionAction.MessagePerson -> person?.let { open(Route.Direct(it.handle)) }
        QuestionAction.OpenPerson -> person?.let { open(Route.Profile(it.handle)) }
        QuestionAction.OpenAbout -> question.about?.postId?.let { open(Route.Thread(it)) }
        QuestionAction.OpenAnswer -> question.postId?.let { open(Route.Thread(it)) }
        QuestionAction.ShareImage -> {
            // The picture shows who was asked. Never who asked.
            val me = state.me ?: return
            val words = question.body?.takeIf { it.isNotBlank() } ?: return
            present(Sheet.Share(ShareItem(ShareItem.Kind.Question, me.toSharePerson(), question = words), showsCard = true))
        }
        else -> Unit
    }
}

@Composable
private fun Confirmation(
    what: Asks,
    question: Question?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val person = question?.author?.username.orEmpty()
    val (title, text, yes) =
        when (what) {
            Asks.Delete -> Triple(tr("confirm.deleteQuestionTitle"), tr("confirm.deleteQuestionBody"), tr("inbox.delete"))
            Asks.Unsend -> Triple(tr("sent.unsendConfirm"), tr("questions.unsend.text"), tr("sent.unsend"))
            Asks.BlockSender -> Triple(tr("questions.block.title"), tr("questions.block.text"), tr("profile.block"))
            Asks.BlockPerson ->
                Triple(tr("questions.blockPerson.title", "username" to person), tr("inbox.chat.blockText"), tr("profile.block"))
        }
    ConfirmDialog(title, text, yes, onConfirm, onDismiss, isDestructive = true)
}

/** The page may be gone by now, so the words can not come from its composition. */
private fun ToastCenter.tell(
    outcome: QuestionOutcome,
    desk: QuestionDesk,
) {
    when (outcome) {
        is QuestionOutcome.Archived ->
            success(
                Strings.text("inbox.question.archived"),
                Toast.Action(Strings.text("inbox.question.undo")) { desk.setArchived(outcome.id, false) { tell(it, desk) } },
            )
        QuestionOutcome.SenderBlocked -> success(Strings.text("questions.sender.blocked"))
        QuestionOutcome.SenderUnblocked -> success(Strings.text("questions.sender.unblocked"))
        QuestionOutcome.Unsent -> success(Strings.text("questions.unsent"))
        is QuestionOutcome.Refused ->
            error(
                Strings.text(
                    when {
                        outcome.isOffline -> "questions.offline"
                        outcome.isAnswered -> "questions.alreadyAnswered"
                        else -> "questions.changeFailed"
                    },
                ),
            )
    }
}
