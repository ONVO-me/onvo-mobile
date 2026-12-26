package me.onvo.feature.search

import androidx.navigation3.runtime.EntryProviderScope
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.result.map
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.platform.network.NetworkStatus
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** People, games and topics in one search. */
object SearchFeature : Feature {
    override val modules =
        listOf(
            module {
                viewModel {
                    val games = get<GamesRepository>()
                    SearchViewModel(
                        get(),
                        get(),
                        get(),
                        get(),
                        findGames = { text -> games.games(GameQuery(text)).load(null).map { it.items.toImmutableList() } },
                        get(),
                        get(),
                        get<NetworkStatus>().isOnline,
                    )
                }
            },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Search> { SearchRoot() }
    }
}
