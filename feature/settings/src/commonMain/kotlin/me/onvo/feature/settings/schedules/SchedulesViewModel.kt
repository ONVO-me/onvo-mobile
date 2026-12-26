package me.onvo.feature.settings.schedules

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.PreferencesRepository
import me.onvo.feature.settings.common.SettingsEffect
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.words

@Immutable
data class SchedulesState(
    /** On the clock of this device, by their start. Null until the list is known. */
    val rows: ImmutableList<Row>? = null,
    val hasFailed: Boolean = false,
    val editor: Editor? = null,
) {
    @Immutable
    data class Row(
        val id: String,
        val hours: ClockHours,
    )

    @Immutable
    data class Editor(
        val hours: ClockHours,
        val problem: Words? = null,
        val isSaving: Boolean = false,
    )
}

sealed interface SchedulesIntent {
    data object Load : SchedulesIntent

    data object StartAdding : SchedulesIntent

    data class Pick(
        val hours: ClockHours,
    ) : SchedulesIntent

    data object Save : SchedulesIntent

    data object StopAdding : SchedulesIntent

    data class Remove(
        val row: SchedulesState.Row,
    ) : SchedulesIntent
}

/**
 * The daily hours of one kind: quiet hours, or the automatic archive.
 *
 * @param offsetMinutes how far the clock of this device is east of UTC, right now.
 */
class SchedulesViewModel(
    private val kind: DailySchedule.Kind,
    private val preferences: PreferencesRepository,
    private val offsetMinutes: () -> Int,
) : SettingsViewModel<SchedulesState, SchedulesIntent>(SchedulesState()) {
    init {
        preferences.schedules
            .onEach { loaded ->
                val rows =
                    loaded.value
                        ?.filter { it.kind == kind }
                        ?.map { SchedulesState.Row(it.id, it.local(offsetMinutes())) }
                        ?.sortedWith(compareBy({ it.hours.start }, { it.hours.end }))
                        ?.toImmutableList()
                update { copy(rows = rows, hasFailed = rows == null && loaded.error != null) }
            }.launchIn(viewModelScope)
        load()
    }

    override fun onIntent(intent: SchedulesIntent) {
        when (intent) {
            SchedulesIntent.Load -> load()
            SchedulesIntent.StartAdding -> update { copy(editor = SchedulesState.Editor(ClockHours.Suggested)) }
            is SchedulesIntent.Pick -> update { copy(editor = editor?.copy(hours = intent.hours, problem = null)) }
            SchedulesIntent.StopAdding -> update { copy(editor = null) }
            SchedulesIntent.Save -> add()
            is SchedulesIntent.Remove -> remove(intent.row)
        }
    }

    private fun load() {
        viewModelScope.launch { preferences.loadSchedules() }
    }

    private fun problem(hours: ClockHours): ClockHours.Problem? = hours.problem(
        state.value.rows
            .orEmpty()
            .map { it.hours },
    )

    private fun utc(hours: ClockHours): ClockHours {
        val offset = offsetMinutes()
        return ClockHours(hours.start.utc(offset), hours.end.utc(offset))
    }

    private fun add() {
        val editor = state.value.editor?.takeIf { !it.isSaving } ?: return
        val problem =
            when (problem(editor.hours)) {
                ClockHours.Problem.Same -> Words("settings.hours.same")
                ClockHours.Problem.Duplicate -> Words("settings.hours.duplicate")
                null -> null
            }
        if (problem != null) return update { copy(editor = editor.copy(problem = problem)) }
        update { copy(editor = editor.copy(isSaving = true)) }
        viewModelScope.launch {
            when (val result = preferences.addSchedule(kind, utc(editor.hours))) {
                is AppResult.Success -> {
                    send(SettingsEffect.Saved)
                    update { copy(editor = null) }
                }
                is AppResult.Failure ->
                    update { copy(editor = editor.copy(problem = result.error.words("settings.hours.saveError"), isSaving = false)) }
            }
        }
    }

    private fun remove(row: SchedulesState.Row) {
        viewModelScope.launch {
            if (!save { preferences.removeSchedule(row.id) }) return@launch
            say(Words("settings.hours.removed")) { putBack(row.hours) }
        }
    }

    private fun putBack(hours: ClockHours) {
        if (problem(hours) != null) return
        viewModelScope.launch {
            save("settings.hours.saveError") {
                when (val result = preferences.addSchedule(kind, utc(hours))) {
                    is AppResult.Success -> AppResult.Success(Unit)
                    is AppResult.Failure -> result
                }
            }
        }
    }
}
