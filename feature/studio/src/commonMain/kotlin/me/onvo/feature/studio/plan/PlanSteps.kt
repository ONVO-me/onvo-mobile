package me.onvo.feature.studio.plan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import me.onvo.core.format.clippedTo
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.Chip
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.StepperRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameLimits

internal val GamePlan.Topic.icon: OnvoIcon
    get() =
        when (this) {
            GamePlan.Topic.Goal -> OnvoIcon.Trophy
            GamePlan.Topic.Controls -> OnvoIcon.Games
            GamePlan.Topic.Style -> OnvoIcon.Palette
            GamePlan.Topic.Progress -> OnvoIcon.Cloud
        }

/** One question. The answer goes into the brief word for word. */
@Composable
internal fun PlanQuestion(
    topic: GamePlan.Topic,
    plan: GamePlan,
    isInFront: Boolean,
    onIntent: (PlanIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    val question = tr("studio.brief.${topic.wire}.question")
    LaunchedEffect(isInFront) {
        if (!isInFront) return@LaunchedEffect
        // From question to question the keyboard stays where it is. The new field has to exist first.
        delay(120.milliseconds)
        if (topic == GamePlan.Topic.Progress) keyboard.clearFocus() else focus.requestFocus()
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(topic.icon, null, size = 18.dp, tint = colors.accent)
                Text(tr("studio.brief.${topic.wire}"), style = OnvoTheme.type.label, color = colors.accent)
            }
            Text(question, Modifier.semantics { heading() }, style = OnvoTheme.type.largeTitle, color = colors.text)
        }
        if (topic == GamePlan.Topic.Progress) Saves(plan.saves) { choice -> onIntent(PlanIntent.Edit { it.copy(saves = choice) }) }
        // A fresh start leaves nothing to describe.
        AnimatedVisibility(topic != GamePlan.Topic.Progress || plan.saves != GamePlan.Saves.Fresh) {
            val answer = plan[topic]
            Column(
                Modifier
                    .fillMaxWidth()
                    .cardSurface(isRaised = true)
                    .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }
                    .padding(OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                GrowingTextField(
                    answer,
                    { onIntent(PlanIntent.Answer(topic, it)) },
                    tr("studio.brief.answer"),
                    Modifier.fillMaxWidth().semantics { contentDescription = question },
                    minLines = 3,
                    maxLines = 8,
                    focusRequester = focus,
                )
                if (answer.length >
                    GamePlan.ANSWER_LIMIT - 60
                ) {
                    CharacterCount(answer.length, GamePlan.ANSWER_LIMIT, Modifier.align(Alignment.End))
                }
            }
        }
        if (topic == GamePlan.Topic.entries.first()) {
            Text(tr("studio.brief.note"), style = OnvoTheme.type.meta, color = colors.textTertiary)
        }
    }
}

@Composable
private fun Saves(
    chosen: GamePlan.Saves?,
    onChoose: (GamePlan.Saves?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for ((saves, icon) in listOf(GamePlan.Saves.Fresh to OnvoIcon.Bolt, GamePlan.Saves.Cloud to OnvoIcon.Cloud)) {
            val isChosen = saves == chosen
            val edge by animateFloatAsState(if (isChosen) 1f else 0f, OnvoMotion.control(), label = "edge")
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable({ onChoose(if (isChosen) null else saves) }, role = Role.RadioButton, haptic = Haptic.Select)
                    .semantics { selected = isChosen }
                    .cardSurface(OnvoShape.xxl, isRaised = true)
                    .border(2.dp, OnvoTheme.colors.accent.copy(alpha = OnvoTheme.colors.accent.alpha * edge), OnvoShape.xxl)
                    .padding(OnvoSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Icon(
                    icon,
                    null,
                    isSolid = isChosen,
                    size = 22.dp,
                    tint = if (isChosen) OnvoTheme.colors.accent else OnvoTheme.colors.textSecondary,
                )
                Text(
                    tr("studio.brief.saves.${saves.wire}"),
                    Modifier.weight(1f),
                    style = OnvoTheme.type.callout,
                    color = OnvoTheme.colors.text,
                )
            }
        }
        Text(tr("studio.brief.saves.note"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textTertiary)
    }
}

/** Name, genre and room: what the draft of the game starts with. */
@Composable
internal fun PlanDetails(
    plan: GamePlan,
    onIntent: (PlanIntent) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        Text(
            tr("studio.brief.details"),
            Modifier.semantics { heading() },
            style = OnvoTheme.type.largeTitle,
            color = OnvoTheme.colors.text,
        )
        OnvoTextField(
            tr("studio.brief.name"),
            plan.title,
            { text -> onIntent(PlanIntent.Edit { it.copy(title = text.clippedTo(GameLimits.title)) }) },
            prompt = tr("studio.new.untitled"),
            limit = GameLimits.title,
        )
        CategoryChoice(plan.category) { category -> onIntent(PlanIntent.Edit { it.copy(category = category) }) }
        GroupedSection(isRaised = true) {
            StepperRow(
                tr("studio.players.capacity"),
                plan.capacity,
                { count -> onIntent(PlanIntent.Edit { it.copy(capacity = count) }) },
                GamePlan.players,
                detail = tr(if (plan.capacity == 1) "studio.players.mode.solo" else "studio.players.mode.multi"),
            )
            ToggleRow(
                tr("studio.players.guests"),
                plan.guests,
                { isOn -> onIntent(PlanIntent.Edit { it.copy(guests = isOn) }) },
                detail = tr(if (plan.guests) "studio.players.guests.on" else "studio.players.guests.off"),
            )
        }
    }
}

@Composable
internal fun CategoryChoice(
    selection: GameCategory,
    onSelect: (GameCategory) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
        Text(tr("games.genre.label"), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
        FlowLayout(lineSpacing = 0.dp) {
            GameCategory.entries.forEach { category ->
                Chip(tr(category.titleKey), { onSelect(category) }, isOn = selection == category, role = Role.RadioButton)
            }
        }
    }
}
