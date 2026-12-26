package me.onvo.feature.studio.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.cardSurface
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.autoDirection
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.feature.studio.create.PlanImage

/** The finished brief. Each part leads back to its question. */
@Composable
internal fun PlanBrief(
    state: PlanState,
    onIntent: (PlanIntent) -> Unit,
) {
    val plan = state.plan
    val canCreate = LocalIsOnline.current || plan.hasProject
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Text(
                    plan.title.ifBlank { tr("studio.new.untitled") },
                    Modifier.semantics { heading() },
                    style = OnvoTheme.type.largeTitle.autoDirection(),
                    color = OnvoTheme.colors.text,
                )
                Text(tr("studio.brief.ready"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
            }
            Pictures(state)
        }
        Column(Modifier.fillMaxWidth().cardSurface(isRaised = true).clip(OnvoShape.card)) {
            if (plan.idea.isNotBlank()) {
                Part("studio.brief.idea", plan.idea)
                Hairline()
            }
            for (topic in GamePlan.Topic.entries) {
                val answer = answer(plan, topic)
                if (answer.isEmpty()) continue
                Part("studio.brief.${topic.wire}", answer) { onIntent(PlanIntent.Go(PlanStep.Question(topic))) }
                Hairline()
            }
            val facts =
                listOf(
                    tr(plan.category.titleKey),
                    trPlural("studio.players.max", plan.capacity),
                    tr(if (plan.guests) "studio.brief.line.guests" else "studio.brief.line.account"),
                )
            Part("studio.players.capacity", facts.joinToString(" · ")) { onIntent(PlanIntent.Go(PlanStep.Details)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            state.problem?.let { Hint(tr(it), icon = OnvoIcon.Alert, tone = HintTone.Danger) }
            OnvoButton(
                tr(if (plan.hasProject) "studio.brief.open" else "studio.brief.draft"),
                { onIntent(PlanIntent.Draft) },
                icon = OnvoIcon.Hammer,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = state.isCreating,
                enabled = canCreate,
            )
            OnvoButton(
                tr("studio.brief.share"),
                { onIntent(PlanIntent.Share) },
                icon = OnvoIcon.Share,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
            )
        }
        Hint(tr("studio.create.computer"), icon = OnvoIcon.Computer)
    }
}

@Composable
private fun answer(
    plan: GamePlan,
    topic: GamePlan.Topic,
): String {
    val answer = plan[topic].trim()
    if (topic != GamePlan.Topic.Progress) return answer
    return when (plan.saves) {
        null -> answer
        GamePlan.Saves.Fresh -> tr("studio.brief.line.fresh")
        GamePlan.Saves.Cloud -> listOf(tr("studio.brief.line.saved"), answer).filter { it.isNotEmpty() }.joinToString("\n\n")
    }
}

@Composable
private fun Pictures(state: PlanState) {
    val reference = state.plan.reference
    if (reference == null && state.picture == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        if (reference != null) {
            CoverImage(reference.cover, reference.title ?: reference.id, Modifier.widthIn(max = 220.dp).weight(1f, fill = false))
        }
        state.picture?.let {
            PlanImage(it, tr("media.photo"), Modifier.size(96.dp).clip(OnvoShape.xl).artEdge(OnvoShape.xl))
        }
    }
}

@Composable
private fun Part(
    titleKey: String,
    text: String,
    onEdit: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onEdit == null) Modifier else Modifier.pressableRow(onClick = onEdit))
            .semantics(mergeDescendants = true) {}
            .padding(OnvoSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.xs)) {
            Text(tr(titleKey), style = OnvoTheme.type.meta, color = OnvoTheme.colors.accent)
            Text(text, style = OnvoTheme.type.callout.autoDirection(), color = OnvoTheme.colors.text)
        }
        if (onEdit != null) Icon(OnvoIcon.Pencil, null, size = 17.dp, tint = OnvoTheme.colors.textTertiary)
    }
}
