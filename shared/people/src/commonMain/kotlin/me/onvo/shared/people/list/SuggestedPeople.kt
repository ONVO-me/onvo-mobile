package me.onvo.shared.people.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.result.AppResult
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.PeopleSearch
import me.onvo.domain.people.offered
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.AuthorRing
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.handle
import me.onvo.shared.people.leftToRight
import me.onvo.shared.people.rememberPeopleActions

/** People to follow: like one profile, or in general when there is nobody like it. */
@Immutable
data class SuggestedPeople(
    val people: ImmutableList<Author>,
    val isSimilar: Boolean = false,
) {
    val titleKey: String get() = if (isSimilar) "people.similar" else "people.suggested"

    companion object {
        /** Null without an account, or when there is nobody. */
        suspend fun load(
            repository: PeopleRepository,
            similarTo: String? = null,
        ): SuggestedPeople? {
            if (similarTo != null) {
                val similar = repository.suggested(limit = 24, similarTo = similarTo)
                if (similar !is AppResult.Success) return null
                if (similar.value.isNotEmpty()) return SuggestedPeople(similar.value, isSimilar = true)
            }
            val others = (repository.suggested(limit = if (similarTo == null) 24 else 8) as? AppResult.Success)?.value
            return others?.takeIf { it.isNotEmpty() }?.let { SuggestedPeople(it) }
        }
    }
}

/**
 * A row of people to follow, for a feed and for a profile that was just followed. Somebody followed
 * here stays in place as "Following". "See all" opens the whole list by itself.
 */
@Composable
fun SuggestedPeople(
    suggested: SuggestedPeople,
    modifier: Modifier = Modifier,
    contentPadding: Dp = OnvoSpacing.page,
) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    // The largest text needs a wider card, but never the whole screen.
    val width = (152.dp * LocalDensity.current.fontScale).coerceIn(152.dp, 240.dp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(
            tr(suggested.titleKey),
            Modifier.padding(horizontal = contentPadding),
            actionTitle = tr("people.seeAll"),
            onAction = { showsAll = true },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = contentPadding),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            items(suggested.people.take(MOST_CARDS), key = { it.id }) { SuggestedCard(it, width) }
        }
    }
    if (showsAll) SuggestedPeopleSheet(suggested) { showsAll = false }
}

@Composable
private fun SuggestedCard(
    person: Author,
    width: Dp,
) {
    val navigator = LocalNavigator.current
    Column(
        Modifier
            .width(width)
            .background(OnvoTheme.colors.card, OnvoShape.card)
            .padding(OnvoSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Column(
            Modifier.fillMaxWidth().pressable(onClick = { navigator.open(Route.Profile(person.handle)) }),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AuthorAvatar(person, Modifier.padding(bottom = OnvoSpacing.sm), size = 64.dp, ring = AuthorRing.None, opens = false)
            AuthorName(person, style = OnvoTheme.type.label)
            Text(
                "@${person.username}".leftToRight(),
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FollowButton(person)
    }
}

/** The whole list, with a field that filters it. It does not search ONVO. */
@Composable
fun SuggestedPeopleSheet(
    suggested: SuggestedPeople,
    onDismiss: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val actions = rememberPeopleActions()
    var text by rememberSaveable { mutableStateOf("") }
    // Read once: somebody followed in here stays in the list as "Following".
    val offered = remember(suggested) { suggested.people.offered(actions.me.value, actions.relationships.value) }
    val people = remember(offered, text) { PeopleSearch.filtered(offered, text) }
    OnvoSheet(onDismiss, SheetStyle.Tall) {
        SheetHeader(tr(suggested.titleKey))
        Box(Modifier.peopleColumn().padding(vertical = OnvoSpacing.sm)) {
            SearchField(text, { text = it }, tr("people.search"))
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (people.isEmpty()) item("nobody") { NoPeople(tr("people.noneHint")) }
            items(people, key = { it.id }) { person ->
                PersonRow(
                    person,
                    Modifier.animateItem().peopleColumn(),
                    detail = person.bio,
                    onClick = {
                        onDismiss()
                        navigator.open(Route.Profile(person.handle))
                    },
                    onLeave = onDismiss,
                ) { FollowButton(person) }
            }
        }
    }
}

private const val MOST_CARDS = 12
