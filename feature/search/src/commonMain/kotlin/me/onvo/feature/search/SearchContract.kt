package me.onvo.feature.search

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Category
import me.onvo.navigation.AppLink

enum class SearchTab(
    val key: String,
) {
    All("search.tab.all"),
    People("search.tab.people"),
    Games("search.tab.games"),
    Topics("search.tab.topics"),
}

/** What one part of the search found. */
data class Found<T>(
    /** Null before the first answer and after a failure. */
    val items: ImmutableList<T>? = null,
    /** The items belong to an older text. */
    val isSearching: Boolean = false,
    val error: AppError? = null,
) {
    val isEmpty: Boolean get() = items?.isEmpty() == true && !isSearching

    /** Nothing to show yet: the place for skeletons. */
    val isWaiting: Boolean get() = items == null && error == null
}

data class SearchState(
    val text: String = "",
    /** [text] as it is searched for. Empty shows what is offered before anybody types. */
    val query: String = "",
    val tab: SearchTab = SearchTab.All,
    val people: Found<Author> = Found(),
    val games: Found<Game> = Found(),
    /** Topics are on the device. The server has no search for the words of posts. */
    val topics: ImmutableList<Category> = persistentListOf(),
    /** Somebody pasted an address of ONVO. */
    val link: AppLink? = null,
    val recent: ImmutableList<Author> = persistentListOf(),
    val suggested: ImmutableList<Author> = persistentListOf(),
    val isOffline: Boolean = false,
) {
    val isSearching: Boolean get() = people.isSearching || games.isSearching

    /** Everything has answered and nothing fits. */
    val isNothing: Boolean get() = people.isEmpty && games.isEmpty && topics.isEmpty() && link == null

    /** Neither part could ask the server. One message is enough then. */
    val error: AppError? get() = people.error?.takeIf { games.error != null && topics.isEmpty() && link == null }

    companion object {
        /** How many rows of each kind the first tab shows. */
        const val FEW = 4

        /** What is offered before anybody types. */
        val topics: ImmutableList<Category> = Category.featured.toImmutableList()
    }
}

sealed interface SearchIntent {
    data class Type(
        val text: String,
    ) : SearchIntent

    data class Show(
        val tab: SearchTab,
    ) : SearchIntent

    data object Retry : SearchIntent

    data class OpenPerson(
        val person: Author,
    ) : SearchIntent

    data class OpenTopic(
        val topic: Category,
    ) : SearchIntent

    data object OpenLink : SearchIntent

    data class Forget(
        val person: Author,
    ) : SearchIntent

    data object ClearRecent : SearchIntent
}

sealed interface SearchEffect {
    data class Profile(
        val handle: String,
    ) : SearchEffect

    data class Topic(
        val slug: String,
    ) : SearchEffect

    data class Link(
        val link: AppLink,
    ) : SearchEffect
}
