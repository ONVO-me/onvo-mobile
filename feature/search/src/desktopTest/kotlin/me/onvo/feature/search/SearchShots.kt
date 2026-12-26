package me.onvo.feature.search

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.people.authors
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures for the eyes. They fail only when something can not be drawn. */
class SearchShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = listOf(ShotSpec()),
        state: (language: String) -> SearchState,
    ) = shoot(name, specs, theme = { spec, inner ->
        Strings.setLanguage(spec.language)
        OnvoTheme(spec.isDark, spec.language) {
            CompositionLocalProvider(
                LocalNavigator provides FakeNavigator(),
            ) { OnvoSheetHost(toasts = remember { ToastCenter() }) { inner() } }
        }
    }) { SearchScreen(state(Strings.language.value)) {} }

    private fun games(language: String) = Samples.games
        .map { game ->
            Game(
                id = game.id,
                version = 1,
                manifest =
                    GameManifest(
                        title = game.title(language),
                        category = GameCategory.of(game.category) ?: GameCategory.Other,
                        images = persistentListOf(game.coverUrl),
                    ),
                creator = Samples.person(game.creatorId).username,
                creatorProfile = GameCreator(game.creatorId),
                ratingAverage = game.rating,
                ratingCount = 12,
            )
        }.toImmutableList()

    private fun results(language: String) = SearchState(
        text = "ga",
        query = "ga",
        people = Found(Samples.authors(language).drop(1).toImmutableList()),
        games = Found(games(language)),
        topics = SearchViewModel.topicsFor("ga"),
    )

    @Test
    fun beforeTyping() {
        picture("search-start", standardShots + extremeShots) { language ->
            val people = Samples.authors(language)
            SearchState(recent = people.subList(1, 4).toImmutableList(), suggested = people.drop(4).toImmutableList())
        }
    }

    @Test
    fun beforeTypingWithoutANetwork() {
        picture("search-start-offline") { SearchState(recent = Samples.authors(it).subList(1, 4).toImmutableList(), isOffline = true) }
    }

    @Test
    fun found() {
        picture("search-results", standardShots + extremeShots, ::results)
        picture("search-games", standardShots) { results(it).copy(tab = SearchTab.Games) }
    }

    @Test
    fun states() {
        picture("search-waiting") { SearchState("ka", "ka", people = Found(isSearching = true), games = Found(isSearching = true)) }
        picture("search-nothing") { SearchState("qqq", "qqq", people = Found(persistentListOf()), games = Found(persistentListOf())) }
        picture("search-link") { SearchState("https://onvo.test/kaito", "https://onvo.test/kaito", link = AppLink.Profile("kaito")) }
        for ((name, error) in listOf("offline" to AppError.Network.NoConnection(), "failed" to AppError.Network.ServerError(500))) {
            picture("search-$name") { language ->
                SearchState(
                    "ka",
                    "ka",
                    people = Found(error = error),
                    games = Found(error = error),
                    recent = Samples.authors(language).subList(1, 3).toImmutableList(),
                )
            }
        }
    }
}
