package me.onvo.feature.settings.schedules

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.TimeRow
import me.onvo.design.components.skeleton
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.DailySchedule
import me.onvo.feature.settings.common.EditorSheet
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsSystem
import me.onvo.feature.settings.common.setting
import me.onvo.feature.settings.common.text
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun SchedulesRoot(
    kind: DailySchedule.Kind,
    system: SettingsSystem = koinInject(),
) {
    val model = koinViewModel<SchedulesViewModel>(key = "schedules-${kind.wire}") { parametersOf(kind) }
    val state by model.state.collectAsStateWithLifecycle()
    SettingsEffects(model.effects)
    ScheduleSection(kind, state, model::onIntent, system.is24Hour())
}

/** The daily hours of one kind, with adding and removing. */
@Composable
fun ScheduleSection(
    kind: DailySchedule.Kind,
    state: SchedulesState,
    onIntent: (SchedulesIntent) -> Unit,
    is24Hour: Boolean,
) {
    val isQuiet = kind == DailySchedule.Kind.Quiet
    val title = if (isQuiet) "hours.quiet" else "hours.archive"
    GroupedSection(Modifier.setting(title), title = tr(title), footer = tr("settings.hours.local")) {
        Text(
            text = tr(if (isQuiet) "settings.hours.quietText" else "settings.hours.archiveText"),
            modifier = Modifier.padding(horizontal = OnvoSpacing.lg).padding(bottom = OnvoSpacing.sm),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
        )
        val rows = state.rows
        when {
            rows != null -> {
                for (row in rows) key(row.id) { HoursRow(row, is24Hour) { onIntent(SchedulesIntent.Remove(row)) } }
                ActionRow(tr("hours.add"), { onIntent(SchedulesIntent.StartAdding) }, icon = OnvoIcon.Plus)
            }
            state.hasFailed ->
                ActionRow(
                    title = tr("settings.hours.error"),
                    onClick = { onIntent(SchedulesIntent.Load) },
                    detail = tr("dm.retry"),
                    icon = OnvoIcon.Refresh,
                )
            else ->
                Row(
                    Modifier.skeleton().heightIn(min = 54.dp).padding(horizontal = OnvoSpacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonLine(width = 170.dp)
                }
        }
    }
    state.editor?.let { HoursEditor(it, onIntent) }
}

@Composable
private fun HoursRow(
    row: SchedulesState.Row,
    is24Hour: Boolean,
    onRemove: () -> Unit,
) {
    val language = LocalLanguage.current
    val text =
        tr(
            "settings.hours.range",
            "start" to OnvoFormat.clock(row.hours.start.minutes, is24Hour, language),
            "end" to OnvoFormat.clock(row.hours.end.minutes, is24Hour, language),
        )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OnvoRow(
            title = text,
            modifier = Modifier.weight(1f),
            detail = if (row.hours.endsNextDay) tr("hours.next") else null,
            icon = OnvoIcon.Clock,
        )
        IconButton(OnvoIcon.Trash, tr("hours.remove") + ", " + text, onRemove, Modifier.padding(end = OnvoSpacing.sm))
    }
}

@Composable
private fun HoursEditor(
    editor: SchedulesState.Editor,
    onIntent: (SchedulesIntent) -> Unit,
) = EditorSheet(
    title = tr("hours.add"),
    onDismiss = { onIntent(SchedulesIntent.StopAdding) },
    onSave = { onIntent(SchedulesIntent.Save) },
    canSave = true,
    isSaving = editor.isSaving,
) {
    val hours = editor.hours
    val pick = { next: ClockHours -> onIntent(SchedulesIntent.Pick(next)) }
    GroupedSection(footer = if (hours.endsNextDay) tr("hours.next") else null, isRaised = true) {
        TimeRow(tr("hours.start"), hours.start.minutes, { pick(hours.copy(start = ClockTime.of(it))) }, enabled = !editor.isSaving)
        TimeRow(tr("hours.end"), hours.end.minutes, { pick(hours.copy(end = ClockTime.of(it))) }, enabled = !editor.isSaving)
    }
    editor.problem?.let {
        Hint(it.text(), Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, OnvoIcon.Alert, HintTone.Danger)
    }
}
