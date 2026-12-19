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
import me.onvo.domain.repository.AccountControls

data class BlockedWordsUiState(
    val words: List<String> = emptyList(),
    val draft: String = "",
    val loading: Boolean = true,
) {
    val canAdd: Boolean get() = draft.trim().isNotEmpty()
}

sealed interface BlockedWordsEffect {
    data class Error(val error: AppError) : BlockedWordsEffect
}

/**
 * ViewModel for `BlockedWordsRoot` (ports iOS `BlockedWordsView` in `SafetyDetailViews.swift`).
 *
 * Performs optimistic add/remove and rolls back cleanly to the previous list on persistence error.
 */
class BlockedWordsViewModel(
    private val accountControls: AccountControls,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(BlockedWordsUiState())
    val state: StateFlow<BlockedWordsUiState> = _state.asStateFlow()

    private val _effect = Channel<BlockedWordsEffect>(Channel.BUFFERED)
    val effect: Flow<BlockedWordsEffect> = _effect.receiveAsFlow()

    fun load() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.blockedWords() }
            val loaded = (result as? AppResult.Success)?.value.orEmpty()
            _state.update { it.copy(words = loaded, loading = false) }
        }
    }

    fun onDraftChanged(value: String) {
        _state.update { it.copy(draft = value) }
    }

    fun add() {
        val current = _state.value
        val normalized = SettingsLogic.normalizeNewBlockedWord(current.draft, current.words) ?: return
        val previous = current.words
        val updated = previous + normalized
        _state.update { it.copy(words = updated, draft = "") }
        persist(updated = updated, revertingTo = previous)
    }

    fun remove(word: String) {
        val previous = _state.value.words
        if (word !in previous) return
        val updated = previous.filterNot { it == word }
        _state.update { it.copy(words = updated) }
        persist(updated = updated, revertingTo = previous)
    }

    private fun persist(
        updated: List<String>,
        revertingTo: List<String>,
    ) {
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.saveBlockedWords(updated) }
            when (result) {
                is AppResult.Success -> _state.update { it.copy(words = result.value) }
                is AppResult.Failure -> {
                    _state.update { it.copy(words = revertingTo) }
                    _effect.send(BlockedWordsEffect.Error(result.error))
                }
            }
        }
    }
}
