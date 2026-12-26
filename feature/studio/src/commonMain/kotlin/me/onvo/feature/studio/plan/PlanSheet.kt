package me.onvo.feature.studio.plan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.feature.studio.SheetActions
import me.onvo.feature.studio.readable

/** Goes from an idea to a brief, one question at a time. Everything happens on this phone. */
@Composable
internal fun ColumnScope.PlanSheet(
    state: PlanState,
    onIntent: (PlanIntent) -> Unit,
) {
    val step = state.step ?: return
    SheetHeader(
        tr("studio.brief.title"),
        leading =
            if (step.index == 0) {
                null
            } else {
                { IconButton(OnvoIcon.ArrowLeft, tr("auth.step.back"), { onIntent(PlanIntent.Go(PlanStep.all[step.index - 1])) }) }
            },
    )
    PlanProgress(step.index, Modifier.align(Alignment.CenterHorizontally).readable().padding(bottom = OnvoSpacing.md))
    val reduceMotion = LocalReduceMotion.current
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    AnimatedContent(
        targetState = step,
        modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
        transitionSpec = {
            val side = forward * if (targetState.index > initialState.index) 1 else -1
            if (reduceMotion) {
                fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade())
            } else {
                (slideInHorizontally(OnvoMotion.layout()) { side * it / 3 } + fadeIn(OnvoMotion.fade())) togetherWith
                    (slideOutHorizontally(OnvoMotion.layout()) { -side * it / 3 } + fadeOut(OnvoMotion.fade()))
            }
        },
        label = "step",
    ) { shown ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.readable().padding(top = OnvoSpacing.md, bottom = OnvoSpacing.xl)) {
                when (shown) {
                    is PlanStep.Question -> PlanQuestion(shown.topic, state.plan, isInFront = shown == step, onIntent)
                    PlanStep.Details -> PlanDetails(state.plan, onIntent)
                    PlanStep.Brief -> PlanBrief(state, onIntent)
                }
            }
        }
    }
    SheetActions {
        when (step) {
            is PlanStep.Question -> {
                val isAnswered = state.plan[step.topic].isNotBlank() || step.topic == GamePlan.Topic.Progress && state.plan.saves != null
                OnvoButton(
                    tr(if (isAnswered) "studio.brief.add" else "studio.brief.skip"),
                    { onIntent(PlanIntent.Next) },
                    kind = if (isAnswered) ButtonKind.Primary else ButtonKind.Secondary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
            PlanStep.Details -> OnvoButton(tr("studio.brief.add"), { onIntent(PlanIntent.Next) }, size = ButtonSize.Large, fullWidth = true)
            PlanStep.Brief ->
                OnvoButton(
                    tr("studio.brief.send"),
                    { onIntent(PlanIntent.Send) },
                    icon = OnvoIcon.Bot,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
        }
    }
}

@Composable
private fun PlanProgress(
    step: Int,
    modifier: Modifier,
) {
    val title = tr("studio.brief.title")
    val count = PlanStep.all.size
    val place = OnvoFormat.leftToRight("${step + 1} / $count")
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = title
            stateDescription = place
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(count) { index ->
            val color by animateColorAsState(
                if (index <= step) OnvoTheme.colors.accent else OnvoTheme.colors.fillPressed,
                OnvoMotion.control(),
                label = "step",
            )
            Box(Modifier.weight(1f).height(4.dp).background(color, OnvoShape.pill))
        }
    }
}
