package me.onvo.presentation.feature.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.MediaCatalog

interface CatalogSearchContract {
    data class State(
        val kind: CatalogKind = CatalogKind.Movie,
        val query: String = "",
        val results: ImmutableList<CatalogItem> = persistentListOf(),
        val isLoading: Boolean = false,
        val failed: Boolean = false,
    ) {
        val trimmedQuery: String
            get() = query.trim()

        val isEmptyResults: Boolean
            get() = !isLoading && !failed && trimmedQuery.length >= ComposerLimits.CATALOG_QUERY_MIN && results.isEmpty()
    }

    sealed interface Intent {
        data class KindSelected(val kind: CatalogKind) : Intent
        data class QueryChanged(val query: String) : Intent
        data object Retry : Intent
        data object Reset : Intent
    }
}

class CatalogSearchViewModel(
    private val mediaCatalog: MediaCatalog,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(CatalogSearchContract.State())
    val state: StateFlow<CatalogSearchContract.State> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var generation: Int = 0

    fun onIntent(intent: CatalogSearchContract.Intent) {
        when (intent) {
            is CatalogSearchContract.Intent.KindSelected -> {
                if (_state.value.kind == intent.kind) return
                _state.update { it.copy(kind = intent.kind) }
                scheduleSearch()
            }
            is CatalogSearchContract.Intent.QueryChanged -> {
                val clamped = intent.query.take(ComposerLimits.CATALOG_QUERY_MAX)
                if (_state.value.query == clamped) return
                _state.update { it.copy(query = clamped) }
                scheduleSearch()
            }
            CatalogSearchContract.Intent.Retry -> scheduleSearch()
            CatalogSearchContract.Intent.Reset -> {
                searchJob?.cancel()
                generation++
                _state.value = CatalogSearchContract.State()
            }
        }
    }

    private fun scheduleSearch() {
        searchJob?.cancel()
        val requestId = ++generation
        val current = _state.value
        val term = current.trimmedQuery
        val kind = current.kind

        if (term.length < ComposerLimits.CATALOG_QUERY_MIN) {
            _state.update { it.copy(results = persistentListOf(), isLoading = false, failed = false) }
            return
        }

        _state.update { it.copy(results = persistentListOf(), isLoading = true, failed = false) }
        searchJob = viewModelScope.launch {
            try {
                delay(ComposerLimits.CATALOG_DEBOUNCE_MS)
                val result = withContext(dispatchers.io) { mediaCatalog.searchCatalog(kind, term) }
                if (requestId != generation) return@launch
                when (result) {
                    is AppResult.Success -> {
                        _state.update {
                            it.copy(
                                results = result.value.toImmutableList(),
                                isLoading = false,
                                failed = false,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update {
                            it.copy(
                                results = persistentListOf(),
                                isLoading = false,
                                failed = true,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }
}
