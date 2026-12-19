package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.BlockedRow
import me.onvo.domain.repository.BlockingRepository

data class BlockedAccountsUiState(
    val rows: List<BlockedRow> = emptyList(),
    val loading: Boolean = true,
)

sealed interface BlockedAccountsEffect {
    data class Error(val error: AppError) : BlockedAccountsEffect
}

/**
 * ViewModel for `BlockedAccountsRoot` (ports iOS `BlockedAccountsView` in `SafetyDetailViews.swift`).
 *
 * Renders BOTH real blocked users and anonymous guest (`vuse`) blocks via `fetchBlockedRows()`,
 * unblocking by mute-row ID (`DELETE settings/blocked/{id}`) with optimistic index-preserving rollback.
 */
class BlockedAccountsViewModel(
    private val blockingRepository: BlockingRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(BlockedAccountsUiState())
    val state: StateFlow<BlockedAccountsUiState> = _state.asStateFlow()

    private val _effect = Channel<BlockedAccountsEffect>(Channel.BUFFERED)
    val effect: Flow<BlockedAccountsEffect> = _effect.receiveAsFlow()

    fun load() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { blockingRepository.fetchBlockedRows() }
            val loaded = (result as? AppResult.Success)?.value.orEmpty()
            _state.update { it.copy(rows = loaded, loading = false) }
        }
    }

    fun unblock(row: BlockedRow) {
        val current = _state.value.rows
        val index = current.indexOfFirst { it.id == row.id }
        if (index < 0) return
        val updated = current.toMutableList().apply { removeAt(index) }
        _state.update { it.copy(rows = updated) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { blockingRepository.unblockRow(row.id) }
            if (result is AppResult.Failure) {
                _state.update { state ->
                    val restored = state.rows.toMutableList()
                    restored.add(index.coerceAtMost(restored.size), row)
                    state.copy(rows = restored)
                }
                _effect.send(BlockedAccountsEffect.Error(result.error))
            }
        }
    }
}
