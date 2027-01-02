package me.onvo.feature.games

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.games.genre.GenreRoot
import me.onvo.feature.games.genre.GenreViewModel
import me.onvo.feature.games.genre.InteractiveGamesRoot
import me.onvo.feature.games.genre.InteractiveGamesViewModel
import me.onvo.feature.games.library.LibraryRoot
import me.onvo.feature.games.library.LibraryViewModel
import me.onvo.feature.games.page.FeedbackSheetRoot
import me.onvo.feature.games.page.GamePageRoot
import me.onvo.feature.games.page.gamePageModule
import me.onvo.feature.games.replies.GameRepliesRoot
import me.onvo.feature.games.search.GameSearchRoot
import me.onvo.feature.games.search.GameSearchViewModel
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.store.GamesRoot
import me.onvo.feature.games.store.StoreViewModel
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

object GamesFeature : Feature {
    override val modules = listOf(storeModule, gamePageModule)

    override val tabs = mapOf<AppTab, @Composable () -> Unit>(AppTab.Games to { GamesRoot() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Game> { GamePageRoot(it.id, it.focus) }
        entry<Route.GameReplies> { GameRepliesRoot(it.id, it.commentId) }
        entry<Route.Genre> { GenreRoot(it.category) }
        entry<Route.InteractiveGames> { InteractiveGamesRoot() }
        entry<Route.Library> { LibraryRoot(it.shelf) }
        entry<Route.GameSearch> { GameSearchRoot(it.shelf) }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.Feedback> { sheet ->
            val navigator = LocalNavigator.current
            FeedbackSheetRoot(sheet.gameId, navigator::dismiss)
        }
    }
}

private val storeModule =
    module {
        factory { GameView(get(), get()) }
        viewModel { StoreViewModel(get(), get(), get(), get()) }
        viewModel { LibraryViewModel(get(), get(), get(), get()) }
        viewModel { GenreViewModel(it.get(), get(), get(), get()) }
        viewModel { InteractiveGamesViewModel(get(), get(), get()) }
        viewModel { GameSearchViewModel(it.get(), get(), get(), get(), get(), get()) }
    }
