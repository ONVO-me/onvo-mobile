package me.onvo.feature.questions.question

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.GroupedSection
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SentStatus

/** Where a question of the viewer stands, and what they can still do about it. */
@Composable
internal fun SentQuestion(
    question: Question,
    hasPlus: Boolean,
    onAction: (QuestionAction) -> Unit,
) {
    val name = question.author?.name ?: tr("inbox.someone")
    Card(Modifier.fillMaxWidth(), spacing = OnvoSpacing.lg) {
        SentSteps(question, onLocked = { onAction(QuestionAction.SeePlans) })
        Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(3.dp)) {
            Text(
                tr(if (question.isAnswered) "sent.replied" else "questions.wait.title"),
                style = OnvoTheme.type.headline,
                color = OnvoTheme.colors.text,
            )
            Text(
                if (question.isAnswered) tr("questions.answered.text") else tr("questions.wait.text", "name" to name),
                style = OnvoTheme.type.callout,
                color = OnvoTheme.colors.textSecondary,
            )
        }
    }
    GroupedSection(
        footer = tr(if (question.isAnonymous) "questions.asked.anonymous" else "questions.asked.named"),
    ) {
        if (!question.isAnswered) {
            ActionRow(
                tr("sent.unsend"),
                { onAction(if (hasPlus) QuestionAction.Unsend else QuestionAction.SeePlans) },
                icon = OnvoIcon.Undo,
                isDestructive = hasPlus,
                trailing = if (hasPlus) null else ({ Icon(OnvoIcon.Lock, null, size = 16.dp, tint = OnvoTheme.colors.textTertiary) }),
            )
        } else if (question.author != null) {
            ActionRow(name, { onAction(QuestionAction.OpenPerson) }, icon = OnvoIcon.PersonCircle)
        }
    }
}

private class Step(
    val key: String,
    val icon: OnvoIcon,
    val isDone: Boolean,
    val isLocked: Boolean = false,
)

/** Sent, seen, answered. The middle one is for ONVO Plus and says so instead of pretending. */
@Composable
private fun SentSteps(
    question: Question,
    onLocked: () -> Unit,
) {
    val delivery = question.sent?.delivery
    val isSeen = question.isAnswered || delivery == SentStatus.Delivery.Seen
    val isLocked = !question.isAnswered && delivery == null
    val steps =
        listOf(
            Step(if (delivery == SentStatus.Delivery.Delivered) "sent.delivered" else "sent.sent", OnvoIcon.Send, isDone = true),
            Step(if (isLocked) "sent.seenLocked" else "sent.seen", if (isLocked) OnvoIcon.Lock else OnvoIcon.Eye, isSeen, isLocked),
            Step("sent.replied", OnvoIcon.Chat, question.isAnswered),
        )
    Row(Modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            val done = tr(if (step.isDone) "questions.step.done" else "questions.step.open", "step" to tr(step.key))
            val place = Modifier.weight(1f)
            Column(
                if (step.isLocked) place.pressable(onLocked, label = tr("questions.step.locked")) else place,
                Arrangement.spacedBy(OnvoSpacing.sm),
                Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepLine(isDone = step.isDone, isThere = index > 0, Modifier.weight(1f))
                    StepMark(step)
                    StepLine(isDone = steps.getOrNull(index + 1)?.isDone == true, isThere = index < steps.lastIndex, Modifier.weight(1f))
                }
                Text(
                    tr(step.key),
                    Modifier.semantics { contentDescription = done },
                    style = OnvoTheme.type.meta.copy(fontWeight = if (step.isDone) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (step.isDone) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun StepMark(step: Step) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .size(40.dp)
            .background(if (step.isDone) colors.action else colors.card, CircleShape)
            .then(if (step.isDone) Modifier else Modifier.border(1.5.dp, colors.fillPressed, CircleShape)),
        Alignment.Center,
    ) {
        Icon(step.icon, null, size = 19.dp, tint = if (step.isDone) colors.onAction else colors.textSecondary)
    }
}

@Composable
private fun StepLine(
    isDone: Boolean,
    isThere: Boolean,
    modifier: Modifier,
) {
    val color = if (isDone) OnvoTheme.colors.ring else OnvoTheme.colors.fillPressed
    Box(modifier.height(2.dp).then(if (isThere) Modifier.background(color) else Modifier))
}
