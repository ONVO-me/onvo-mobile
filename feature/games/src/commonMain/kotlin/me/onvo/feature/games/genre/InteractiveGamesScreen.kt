package me.onvo.feature.games.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.feature.games.list.ActiveFilters
import me.onvo.feature.games.list.FilterButton
import me.onvo.feature.games.list.PageGrid
import me.onvo.feature.games.list.bleed
import me.onvo.feature.games.list.gameGrid
import me.onvo.feature.games.list.wide
import me.onvo.feature.games.state.GameList
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.StoreLayout
import me.onvo.feature.games.state.on
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.platform.network.NetworkStatus
import org.koin.compose.viewmodel.koinViewModel

@Immutable
data class InteractiveGamesState(
    val list: GameListState = GameListState(base = GameQuery(mode = GameQuery.Mode.Interactive)),
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
)

sealed interface InteractiveGamesIntent {
    data object Refresh : InteractiveGamesIntent

    data class Results(
        val intent: GameListIntent,
    ) : InteractiveGamesIntent
}

/** Interactive games of the Store where members create personal links (`InteractiveGamesView.swift`). */
class InteractiveGamesViewModel(
    games: GamesRepository,
    view: GameView,
    private val network: NetworkStatus,
    clock: Clock = Clock.System,
) : MviViewModel<InteractiveGamesState, InteractiveGamesIntent, Nothing>(InteractiveGamesState()) {
    private val list =
        GameList(
            viewModelScope,
            GameListOrigin.Store,
            GameQuery(mode = GameQuery.Mode.Interactive),
            clock,
            present = view::of,
            source = games::games,
        )

    init {
        list.state.onEach { update { copy(list = it) } }.launchIn(viewModelScope)
        network.isOnline.onEach { update { copy(isOnline = it) } }.launchIn(viewModelScope)
        network.isOnline
            .drop(1)
            .filter { it }
            .onEach { list.refresh() }
            .launchIn(viewModelScope)
        SessionGeneration.state
            .drop(1)
            .onEach { list.refresh() }
            .launchIn(viewModelScope)
    }

    suspend fun watch() {
        list.open().join()
        while (true) {
            delay(NUMBERS_EVERY)
            if (network.isOnline.value) list.update()
        }
    }

    override fun onIntent(intent: InteractiveGamesIntent) {
        when (intent) {
            InteractiveGamesIntent.Refresh -> refresh()
            is InteractiveGamesIntent.Results -> list.on(intent.intent)
        }
    }

    private fun refresh() {
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            list.refresh().join()
            update { copy(isRefreshing = false) }
        }
    }

    private companion object {
        val NUMBERS_EVERY = 30.seconds
    }
}

@Composable
fun InteractiveGamesRoot(
    viewModel: InteractiveGamesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.watch() } }
    InteractiveGamesScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBack = navigator::back,
        onBrowseStore = { navigator.open(AppLink.Store(category = null)) },
    )
}

@Composable
internal fun InteractiveGamesScreen(
    state: InteractiveGamesState,
    onIntent: (InteractiveGamesIntent) -> Unit,
    onBack: () -> Unit,
    onBrowseStore: () -> Unit,
) {
    val grid = rememberLazyGridState()
    val onGrid: (GameListIntent) -> Unit = { onIntent(InteractiveGamesIntent.Results(it)) }
    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = tr("games.filters.mode.interactive"),
                onBack = onBack,
                isLarge = false,
            ) {
                FilterButton(state.list, onGrid, surface = IconButtonSurface.Plain)
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hasLargeText = isLargeText()
            val layout = remember(maxWidth, hasLargeText) { StoreLayout(maxWidth, hasLargeText) }
            PullToRefresh(state.isRefreshing, { onIntent(InteractiveGamesIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
                PageGrid(layout, padding, grid) {
                    val isOffline =
                        !state.isOnline &&
                            state.list.rows.items.isNotEmpty()
                    if (state.list.isFiltered || isOffline) {
                        wide("filters") {
                            Column(Modifier.bleed(layout.margin), Arrangement.spacedBy(OnvoSpacing.md)) {
                                if (isOffline) {
                                    OfflineBanner(Modifier.padding(horizontal = layout.margin), tr("games.offline.saved"))
                                }
                                if (state.list.isFiltered) ActiveFilters(state.list, onGrid, layout.margin)
                            }
                        }
                    }
                    gameGrid(state.list, "interactive", layout, onGrid, empty = {
                        EmptyState(
                            tr("games.none.title"),
                            Modifier.padding(vertical = OnvoSpacing.xl),
                            art = EmptyArt.Games,
                            message = tr("games.none.body"),
                        ) {
                            OnvoButton(tr("games.library.browse"), onBrowseStore, kind = ButtonKind.Secondary)
                        }
                    })
                }
            }
        }
    }
}
