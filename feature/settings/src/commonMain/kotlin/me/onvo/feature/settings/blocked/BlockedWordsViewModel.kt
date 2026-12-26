package me.onvo.feature.settings.blocked

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.account.BlockedWords
import me.onvo.domain.account.PreferencesRepository
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.feature.settings.common.Words

@Immutable
data class BlockedWordsState(
    /** Null until the list is known. Saving before that would replace a list that nobody can see. */
    val words: ImmutableList<String>? = null,
    val error: AppError? = null,
    val text: String = "",
    val problem: Words? = null,
    val isSaving: Boolean = false,
) {
    val canEdit: Boolean get() = words != null && error == null && !isSaving
}

sealed interface BlockedWordsIntent {
    data object Load : BlockedWordsIntent

    data class Type(
        val text: String,
    ) : BlockedWordsIntent

    data object Add : BlockedWordsIntent

    data class Remove(
        val word: String,
    ) : BlockedWordsIntent
}

class BlockedWordsViewModel(
    private val preferences: PreferencesRepository,
) : SettingsViewModel<BlockedWordsState, BlockedWordsIntent>(BlockedWordsState()) {
    init {
        preferences.blockedWords
            .onEach { update { copy(words = it.value?.toImmutableList(), error = it.error) } }
            .launchIn(viewModelScope)
        load()
    }

    override fun onIntent(intent: BlockedWordsIntent) {
        when (intent) {
            BlockedWordsIntent.Load -> load()
            is BlockedWordsIntent.Type -> update { copy(text = intent.text, problem = null) }
            BlockedWordsIntent.Add -> add()
            is BlockedWordsIntent.Remove -> remove(intent.word)
        }
    }

    private fun load() {
        viewModelScope.launch { preferences.loadBlockedWords() }
    }

    private fun add() {
        val now = state.value
        val words = now.words
        if (!now.canEdit || words == null || now.text.isBlank()) return
        when (val reading = BlockedWords.reading(now.text, words)) {
            is BlockedWords.Reading.Refused -> update { copy(problem = Words(key(reading.problem), "count" to BlockedWords.LIMIT)) }
            is BlockedWords.Reading.Words -> replace(reading.all) { update { if (text == now.text) copy(text = "") else this } }
        }
    }

    private fun remove(word: String) {
        val words = state.value.words
        if (!state.value.canEdit || words == null) return
        replace(words - word) {}
    }

    /** The server takes the whole list, so one change waits for the other. */
    private fun replace(
        all: List<String>,
        onSaved: () -> Unit,
    ) {
        update { copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            if (save("settings.words.saveError") { preferences.setBlockedWords(all) }) onSaved()
            update { copy(isSaving = false) }
        }
    }

    private fun key(problem: BlockedWords.Problem) = when (problem) {
        BlockedWords.Problem.Short -> "settings.words.short"
        BlockedWords.Problem.Duplicate -> "settings.words.duplicate"
        BlockedWords.Problem.Limit -> "settings.words.limit"
    }
}
