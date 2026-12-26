package me.onvo.shared.people.picker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorRing
import me.onvo.shared.people.PersonRow

/**
 * Chooses people: a search field, the chosen ones as chips, then recent and suggested people or
 * what the search found. Several can be chosen up to the limit of the [model].
 *
 * The caller owns the sheet around it, its title and its button, and reads `model.state.picked`.
 *
 * @param header stands above the field, such as the name of a new group.
 * @param hint what to do when nobody fits.
 */
@Composable
fun PeoplePicker(
    model: PeoplePickerModel,
    modifier: Modifier = Modifier,
    hint: String? = null,
    focusesSearch: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(bottom = OnvoSpacing.xl),
    header: (@Composable () -> Unit)? = null,
) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.start() }
    PeoplePickerContent(state, model::search, model::toggle, model::retry, modifier, hint, focusesSearch, contentPadding, header)
}

/** [PeoplePicker] without its model, for screens that keep the state themselves. */
@Composable
fun PeoplePickerContent(
    state: PeoplePickerState,
    onSearch: (String) -> Unit,
    onToggle: (Author) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    focusesSearch: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(bottom = OnvoSpacing.xl),
    header: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val toggle = { person: Author ->
        haptics.play(Haptic.Select)
        onToggle(person)
    }
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = OnvoSize.readable).padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            header?.invoke()
            SearchField(
                text = state.query,
                onTextChange = onSearch,
                prompt = tr("inbox.group.search"),
                isLoading = state.isSearching,
                focusesOnAppear = focusesSearch,
            )
            AnimatedVisibility(state.picked.isNotEmpty()) { PickedPeople(state, toggle) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, horizontalAlignment = Alignment.CenterHorizontally) {
            peopleChoices(state, onRetry, hint) { person ->
                PickRow(person, state.isPicked(person), state.canToggle(person)) { toggle(person) }
            }
        }
    }
}

/**
 * The people a sheet offers, as items of any list: recent and suggested ones, or what the search
 * found, with skeletons, an empty state and a way to try again.
 */
fun LazyListScope.peopleChoices(
    state: PeoplePickerState,
    onRetry: () -> Unit,
    hint: String? = null,
    row: @Composable (Author) -> Unit,
) {
    val found = state.found
    if (found != null) {
        when {
            found.isNotEmpty() -> rows("found", found, row)
            state.isSearching -> item("waiting") { Waiting() }
            state.searchError != null -> item("failure") { Failure(onRetry) }
            else -> item("nobody") { Nobody(hint) }
        }
        return
    }
    val suggested = state.suggested.value.orEmpty()
    section("recent", "inbox.new.recent", state.recent, row)
    section("suggested", "inbox.new.suggested", suggested, row)
    if (state.recent.isEmpty() && suggested.isEmpty()) {
        when (state.suggested) {
            LoadState.Idle, LoadState.Loading -> item("waiting") { Waiting() }
            is LoadState.Failed -> item("failure") { Failure(onRetry) }
            is LoadState.Loaded -> item("nobody") { Nobody(hint) }
        }
    }
}

private fun LazyListScope.section(
    name: String,
    title: String,
    people: List<Author>,
    row: @Composable (Author) -> Unit,
) {
    if (people.isEmpty()) return
    item("$name-title", contentType = "title") { SectionHeader(tr(title), Modifier.column().padding(top = OnvoSpacing.lg)) }
    rows(name, people, row)
}

private fun LazyListScope.rows(
    name: String,
    people: List<Author>,
    row: @Composable (Author) -> Unit,
) = items(people, key = { "$name-${it.id}" }, contentType = { "person" }) { person ->
    Box(Modifier.animateItem().column()) { row(person) }
}

private fun Modifier.column(): Modifier = widthIn(max = OnvoSize.readable).fillMaxWidth().padding(horizontal = OnvoSpacing.page)

/** A person with a mark that says whether they are chosen. The whole row is one switch. */
@Composable
fun PickRow(
    person: Author,
    isPicked: Boolean,
    isEnabled: Boolean = true,
    onToggle: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .pressable(enabled = isEnabled, role = Role.Checkbox, onClick = onToggle)
            .semantics(mergeDescendants = true) { toggleableState = ToggleableState(isPicked) }
            .alpha(if (isEnabled || isPicked) 1f else 0.42f),
    ) {
        PersonRow(person, hasMenu = false, isButton = false) {
            Icon(
                if (isPicked) OnvoIcon.CheckCircle else OnvoIcon.PlusCircle,
                null,
                isSolid = isPicked,
                size = 26.dp,
                tint = if (isPicked) colors.ring else colors.textTertiary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickedPeople(
    state: PeoplePickerState,
    onRemove: (Author) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for (person in state.picked) PickedChip(person, state.canToggle(person)) { onRemove(person) }
    }
}

@Composable
private fun PickedChip(
    person: Author,
    isEnabled: Boolean,
    onRemove: () -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = OnvoSize.touch)
            .pressable(enabled = isEnabled, label = tr("inbox.group.unpick", "name" to person.name), onClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .background(OnvoTheme.colors.fill, OnvoShape.pill)
                .heightIn(min = 36.dp)
                .padding(start = 5.dp, end = OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuthorAvatar(person, size = 26.dp, ring = AuthorRing.None, opens = false)
            Text(
                person.name,
                Modifier.widthIn(max = 160.dp),
                style = OnvoTheme.type.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isEnabled) Icon(OnvoIcon.Close, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun Waiting() = SkeletonList(7) { SkeletonRow(avatar = 46.dp) }

@Composable
private fun Failure(onRetry: () -> Unit) = EmptyState(tr("inbox.new.error"), art = EmptyArt.Broken) {
    OnvoButton(tr("dm.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
}

@Composable
private fun Nobody(hint: String?) = EmptyState(tr("inbox.new.none"), art = EmptyArt.Search, message = hint)
