package me.onvo.shared.people.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.handle

/**
 * People from any page source, with follow buttons, skeletons, an empty and an error state, and
 * the pages after the first one.
 *
 * ```kotlin
 * PeopleList(remember(id) { stories.likersSource(id) }, empty = { EmptyState(…) })
 * ```
 *
 * @param source keep it with `remember`. Another source loads another list in place.
 * @param onOpen replaces opening the profile, for a sheet that has to close first.
 */
@Composable
fun PeopleList(
    source: PageSource<Author>,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = OnvoSpacing.xl),
    detail: (Author) -> String? = { null },
    onOpen: ((Author) -> Unit)? = null,
    onLeave: () -> Unit = {},
    empty: @Composable () -> Unit = { NoPeople() },
    trailing: @Composable (Author) -> Unit = { FollowButton(it) },
) {
    val scope = rememberCoroutineScope()
    val list = remember(source) { PagedList(scope, source) { it.id } }
    val state by list.state.collectAsStateWithLifecycle()
    LaunchedEffect(list) { list.load() }
    LazyColumn(modifier.fillMaxSize(), listState, contentPadding, horizontalAlignment = Alignment.CenterHorizontally) {
        people(state, onSeen = list::loadMore, onRetry = { list.load() }, onMore = { list.loadMore() }, empty = empty) { person ->
            PersonRow(
                person,
                detail = detail(person),
                onClick = onOpen?.let { { it(person) } },
                onLeave = onLeave,
                trailing = { trailing(person) },
            )
        }
    }
}

/**
 * The rows of a list of people, for a screen that has more in the same list.
 *
 * @param onSeen a row came on screen, for the page after the last one.
 */
fun LazyListScope.people(
    state: PagedState<Author>,
    onSeen: (Author) -> Unit,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    empty: @Composable () -> Unit = { NoPeople() },
    row: @Composable (Author) -> Unit,
) {
    val error = state.error
    when {
        state.isFirstLoad -> item("people-waiting") { PeopleSkeleton() }
        error != null -> item("people-failed") { ErrorState(error, onRetry = onRetry) }
        state.items.isEmpty() && !state.hasMore -> item("people-empty") { empty() }
        else -> {
            items(state.items, key = { it.id }, contentType = { "person" }) { person ->
                LaunchedEffect(person.id, state.items.size) { onSeen(person) }
                Box(Modifier.animateItem().peopleColumn()) { row(person) }
            }
            item("people-end") { LoadMoreFooter(state, onMore) }
        }
    }
}

/** Who liked, who is coming, who saw it: a list of people in a sheet of its own. */
@Composable
fun PeopleListSheet(
    title: String,
    source: PageSource<Author>,
    onDismiss: () -> Unit,
    detail: (Author) -> String? = { null },
    empty: @Composable () -> Unit = { NoPeople() },
) {
    OnvoSheet(onDismiss, SheetStyle.Half) { PeopleListContent(title, source, detail, empty) }
}

/** The inside of [PeopleListSheet], for a sheet that the shell shows. */
@Composable
fun PeopleListContent(
    title: String,
    source: PageSource<Author>,
    detail: (Author) -> String? = { null },
    empty: @Composable () -> Unit = { NoPeople() },
) {
    val navigator = LocalNavigator.current
    val dismiss = LocalSheetDismiss.current ?: navigator::dismiss
    Column(Modifier.fillMaxSize()) {
        SheetHeader(title)
        PeopleList(
            source,
            detail = detail,
            onOpen = {
                dismiss()
                navigator.open(Route.Profile(it.handle))
            },
            onLeave = dismiss,
            empty = empty,
        )
    }
}

@Composable
fun NoPeople(hint: String? = null) {
    EmptyState(tr("people.none"), art = EmptyArt.People, message = hint)
}

@Composable
fun PeopleSkeleton(count: Int = 8) {
    SkeletonList(count) { SkeletonRow(avatar = 46.dp) }
}

/** The margin of a list of people, and its width on a tablet. */
fun Modifier.peopleColumn(): Modifier = widthIn(max = OnvoSize.readable).fillMaxWidth().padding(horizontal = OnvoSpacing.page)
