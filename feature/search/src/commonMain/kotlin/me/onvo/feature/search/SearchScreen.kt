package me.onvo.feature.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.isOffline
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameRow
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.list.peopleColumn
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun SearchRoot() {
    val model = koinViewModel<SearchViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is SearchEffect.Profile -> navigator.open(Route.Profile(effect.handle))
                is SearchEffect.Topic -> navigator.open(Route.Category(effect.slug))
                is SearchEffect.Link -> navigator.open(effect.link)
            }
        }
    }
    SearchScreen(state, model::onIntent)
}

@Composable
internal fun SearchScreen(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) {
    val navigator = LocalNavigator.current
    // The keyboard comes with the first visit, not with the way back from a profile.
    val focuses = rememberSaveable { state.text.isEmpty() }
    OnvoPage(topBar = { OnvoTopBar(tr("search.title"), onBack = navigator::back) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SearchField(
                text = state.text,
                onTextChange = { onIntent(SearchIntent.Type(it)) },
                prompt = tr("search.prompt"),
                modifier = Modifier.peopleColumn().padding(vertical = OnvoSpacing.sm),
                isLoading = state.isSearching,
                focusesOnAppear = focuses,
            )
            if (state.query.isNotEmpty() && state.link == null) {
                ChipBar(
                    selection = state.tab,
                    choices = SearchTab.entries.map { Choice(it, tr(it.key)) }.toImmutableList(),
                    onSelect = { onIntent(SearchIntent.Show(it)) },
                )
            }
            // Another tab and another text begin at the top.
            val list =
                rememberSaveable(state.tab, state.query, saver = LazyListState.Saver) {
                    LazyListState()
                }
            LazyColumn(
                Modifier.fillMaxSize().closesKeyboard(),
                list,
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + OnvoSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.query.isEmpty() && state.link == null) offers(state, onIntent) else results(state, onIntent)
            }
        }
    }
}

/** Somebody who scrolls reads, and wants to see more than half a screen. */
@Composable
private fun Modifier.closesKeyboard(): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    val connection =
        remember(keyboard) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput) keyboard?.hide()
                    return Offset.Zero
                }
            }
        }
    return nestedScroll(connection)
}

// Before typing

private fun LazyListScope.offers(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) {
    if (state.isOffline) item("offline") { Offline() }
    recent(state, onIntent)
    header("topics", "discover.topics")
    item("topics") { TopicTiles(SearchState.topics, Modifier.peopleColumn()) { onIntent(SearchIntent.OpenTopic(it)) } }
    if (state.suggested.isNotEmpty()) {
        header("suggested", "people.suggested")
        people("suggested", state.suggested, 1f, onIntent)
    }
}

private fun LazyListScope.recent(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) {
    if (state.recent.isEmpty()) return
    item("recent-title") {
        SectionHeader(
            tr("people.recent"),
            Modifier.peopleColumn().padding(top = OnvoSpacing.sm),
            actionTitle = tr("people.clearRecent"),
            onAction = { onIntent(SearchIntent.ClearRecent) },
        )
    }
    items(state.recent, key = { "recent-${it.id}" }, contentType = { "person" }) { person ->
        PersonRow(person, Modifier.animateItem().peopleColumn(), onClick = { onIntent(SearchIntent.OpenPerson(person)) }) {
            IconButton(
                OnvoIcon.Close,
                tr("people.forget", "name" to person.name),
                { onIntent(SearchIntent.Forget(person)) },
                tint = OnvoTheme.colors.textTertiary,
            )
        }
    }
}

// Results

private fun LazyListScope.results(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) {
    if (state.link != null) {
        item("link") { LinkRow(state.text.trim(), Modifier.peopleColumn()) { onIntent(SearchIntent.OpenLink) } }
        return
    }
    when (state.tab) {
        SearchTab.All -> everything(state, onIntent)
        SearchTab.People ->
            part("people", state.people, "people.none", { onIntent(SearchIntent.Retry) }) { found, alpha ->
                people("people", found, alpha, onIntent)
            }
        SearchTab.Games ->
            part("games", state.games, "search.none.games", { onIntent(SearchIntent.Retry) }) { found, alpha ->
                items(found, key = { "games-${it.id}" }, contentType = { "game" }) { game ->
                    GameRow(game, "search", Modifier.animateItem().peopleColumn().alpha(alpha))
                }
            }
        SearchTab.Topics ->
            if (state.topics.isEmpty()) {
                item("topics-none") { EmptyState(tr("search.none.topics"), art = EmptyArt.Search, message = tr("search.none.hint")) }
            } else {
                topics(state, onIntent)
            }
    }
}

private fun LazyListScope.everything(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) {
    val error = state.error
    if (error != null) {
        item("failed") { Failed(error.isOffline) { onIntent(SearchIntent.Retry) } }
        recent(state, onIntent)
        return
    }
    if (state.isNothing) {
        item("nothing") {
            EmptyState(tr("search.none.title", "query" to state.text.trim()), art = EmptyArt.Search, message = tr("search.none.hint"))
        }
        return
    }
    topics(state, onIntent)
    val people = state.people.items.orEmpty()
    if (people.isNotEmpty()) {
        header("people", "search.tab.people", more = SearchTab.People.takeIf { people.size > SearchState.FEW }, onIntent)
        people("people", people.take(SearchState.FEW), state.people.alpha, onIntent)
    }
    val games = state.games.items.orEmpty()
    if (games.isNotEmpty()) {
        header("games", "search.tab.games", more = SearchTab.Games.takeIf { games.size > SearchState.FEW }, onIntent)
        items(games.take(SearchState.FEW), key = { "games-${it.id}" }, contentType = { "game" }) { game ->
            GameRow(game, "search", Modifier.animateItem().peopleColumn().alpha(state.games.alpha))
        }
    }
    if (state.people.isWaiting || state.games.isWaiting) item("waiting") { Waiting() }
}

private fun <T> LazyListScope.part(
    name: String,
    found: Found<T>,
    none: String,
    onRetry: () -> Unit,
    rows: LazyListScope.(List<T>, Float) -> Unit,
) {
    val items = found.items
    val error = found.error
    when {
        error != null -> item("$name-failed") { Failed(error.isOffline, onRetry) }
        items == null -> item("$name-waiting") { Waiting() }
        found.isEmpty -> item("$name-none") { EmptyState(tr(none), art = EmptyArt.Search, message = tr("search.none.hint")) }
        else -> rows(items, found.alpha)
    }
}

/** Answers to an older text step back until the new ones are there. */
private val Found<*>.alpha: Float get() = if (isSearching) 0.5f else 1f

private fun LazyListScope.topics(
    state: SearchState,
    onIntent: (SearchIntent) -> Unit,
) = items(state.topics, key = { "topic-${it.slug}" }, contentType = { "topic" }) { topic ->
    TopicRow(topic, Modifier.animateItem().peopleColumn()) { onIntent(SearchIntent.OpenTopic(topic)) }
}

private fun LazyListScope.people(
    name: String,
    people: List<Author>,
    alpha: Float,
    onIntent: (SearchIntent) -> Unit,
) = items(people, key = { "$name-${it.id}" }, contentType = { "person" }) { person ->
    PersonRow(
        person,
        Modifier.animateItem().peopleColumn().alpha(alpha),
        detail = person.bio,
        onClick = { onIntent(SearchIntent.OpenPerson(person)) },
    ) { FollowButton(person) }
}

private fun LazyListScope.header(
    name: String,
    title: String,
    more: SearchTab? = null,
    onIntent: (SearchIntent) -> Unit = {},
) = item("$name-title", contentType = "title") {
    SectionHeader(
        tr(title),
        Modifier.peopleColumn().padding(top = OnvoSpacing.lg, bottom = OnvoSpacing.xs),
        actionTitle = more?.let { tr("people.seeAll") },
        onAction = { if (more != null) onIntent(SearchIntent.Show(more)) },
    )
}

@Composable
private fun Waiting() {
    SkeletonList(6) { SkeletonRow(avatar = 46.dp) }
}

@Composable
private fun Failed(
    isOffline: Boolean,
    onRetry: () -> Unit,
) {
    if (isOffline) {
        Offline()
        return
    }
    EmptyState(tr("people.error"), art = EmptyArt.Broken, message = tr("error.hint")) {
        OnvoButton(tr("timeline.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
    }
}

@Composable
private fun Offline() = InfoNote(tr("search.offline"), Modifier.peopleColumn().padding(vertical = OnvoSpacing.md), icon = OnvoIcon.Offline)
