package me.onvo.shared.tools.catalog

import androidx.compose.runtime.Immutable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.core.text.trimmedTo
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogRepository

@Immutable
data class CatalogSearch(
    val kind: CatalogKind,
    val query: String = "",
    val results: LoadState<ImmutableList<CatalogItem>> = LoadState.Idle,
    /** A request is on its way, also while older results are still shown. */
    val isSearching: Boolean = false,
)

/**
 * Searches while somebody types, and keeps what it found for each of the lists.
 *
 * It belongs to a view model or to the scope of a composable, which ends its requests.
 */
class CatalogFinder(
    private val scope: CoroutineScope,
    private val catalog: CatalogRepository,
    kind: CatalogKind = CatalogKind.Movie,
    query: String = "",
) {
    private val current = MutableStateFlow(CatalogSearch(kind))
    val state: StateFlow<CatalogSearch> = current.asStateFlow()

    private val found = HashMap<Pair<CatalogKind, String>, ImmutableList<CatalogItem>>()
    private var request: Job? = null

    init {
        if (query.isNotBlank()) {
            current.update { it.copy(query = query) }
            look(waits = false)
        }
    }

    fun type(query: String) {
        val before = term(current.value.query)
        current.update { it.copy(query = query) }
        if (term(query) != before) look(waits = true)
    }

    fun choose(kind: CatalogKind) {
        if (kind == current.value.kind) return
        // The results of the other list say nothing about this one.
        current.update { it.copy(kind = kind, results = LoadState.Idle) }
        look(waits = false)
    }

    fun retry() = look(waits = false)

    private fun look(waits: Boolean) {
        request?.cancel()
        val kind = current.value.kind
        val term = term(current.value.query)
        if (term.length < SHORTEST) {
            current.update { it.copy(results = LoadState.Idle, isSearching = false) }
            return
        }
        val key = kind to term.lowercase()
        found[key]?.let { known ->
            current.update { it.copy(results = LoadState.Loaded(known), isSearching = false) }
            return
        }
        // Old results stay while the next word is typed.
        current.update { it.copy(results = if (it.results.value == null) LoadState.Loading else it.results, isSearching = true) }
        request =
            scope.launch {
                if (waits) delay(PAUSE)
                val results =
                    when (val answer = catalog.search(kind, term)) {
                        is AppResult.Success -> {
                            val items = answer.value.distinctBy { it.kind to it.id }.toImmutableList()
                            found[key] = items
                            LoadState.Loaded(items)
                        }
                        is AppResult.Failure -> LoadState.Failed(answer.error)
                    }
                current.update { it.copy(results = results, isSearching = false) }
            }
    }

    private fun term(query: String) = query.trimmedTo(LONGEST)

    companion object {
        /** The server answers nothing below this. */
        const val SHORTEST = 2
        const val LONGEST = 100
        private val PAUSE = 350.milliseconds
    }
}
