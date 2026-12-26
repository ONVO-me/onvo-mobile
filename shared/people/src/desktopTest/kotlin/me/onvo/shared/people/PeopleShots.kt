package me.onvo.shared.people

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.state.LoadState
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.Relationships
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.stories.StoryTray
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.people.list.people
import me.onvo.shared.people.list.peopleColumn
import me.onvo.shared.people.mention.MentionMembers
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.people.mention.MentionSuggestions
import me.onvo.shared.people.picker.PeoplePickerContent
import me.onvo.shared.people.picker.PeoplePickerState
import me.onvo.shared.people.report.ReportForm
import me.onvo.shared.people.report.ReportState
import me.onvo.shared.people.report.ReportSubject
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.people.authors
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures for the eyes. They fail only when something can not be drawn. */
class PeopleShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable (List<Author>) -> Unit,
    ) = shoot(name, specs, theme = { spec, inner ->
        Strings.setLanguage(spec.language)
        val people = Samples.authors(spec.language)
        val follows = FakeFollows()
        follows.relationships.value =
            Relationships(
                follows = persistentMapOf("p-3" to FollowState.Following, "p-4" to FollowState.Requested),
                blocks = persistentMapOf("p-5" to true),
            )
        val services =
            remember {
                PeopleServices(
                    FakeSession(people.first()),
                    FakePeople(),
                    follows,
                    MutableStateFlow(StoryTray()),
                    PublicAddress("https://site.test"),
                    CoroutineScope(Dispatchers.Unconfined),
                )
            }
        OnvoTheme(spec.isDark, spec.language) {
            CompositionLocalProvider(LocalNavigator provides FakeNavigator(), LocalPeopleServices provides services) {
                OnvoSheetHost(
                    toasts = remember { ToastCenter() },
                ) { Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { inner() } }
            }
        }
    }) { content(Samples.authors(Strings.language.value)) }

    @Test
    fun rows() {
        picture("people-rows", standardShots + extremeShots) { people ->
            LazyColumn(Modifier.fillMaxSize().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                item { SuggestedPeople(SuggestedPeople(people.drop(1).toImmutableList())) }
                people(
                    PagedState(people.toImmutableList(), PagedPhase.Loaded),
                    {},
                    {},
                    {},
                ) { PersonRow(it, detail = it.bio) { FollowButton(it) } }
            }
        }
    }

    @Test
    fun states() {
        picture("people-states") {
            Column(Modifier.fillMaxSize().padding(top = 40.dp), Arrangement.spacedBy(OnvoSpacing.xl)) {
                for (phase in listOf(PagedPhase.Loading, PagedPhase.Failed(AppError.Network.NoConnection()), PagedPhase.Loaded)) {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) { people(PagedState(phase = phase), {}, {}, {}) { } }
                }
            }
        }
    }

    @Test
    fun picker() {
        picture("people-picker", standardShots + extremeShots.take(1)) { people ->
            val state =
                PeoplePickerState(
                    recent = people.subList(1, 4).toImmutableList(),
                    suggested = LoadState.Loaded(people.drop(4).toImmutableList()),
                    picked = people.subList(2, 5).toImmutableList(),
                    limit = 3,
                )
            Box(Modifier.padding(top = 40.dp)) { PeoplePickerContent(state, {}, {}, {}) }
        }
    }

    @Test
    fun mentions() {
        picture("people-mentions") { people ->
            val scope = rememberCoroutineScope()
            val state = remember { MentionState(scope, MentionMembers(people, me = "p-1")).also { it.onChange("@") } }
            Column(Modifier.fillMaxSize().padding(OnvoSpacing.page), Arrangement.Bottom) { MentionSuggestions(state, {}) }
        }
    }

    @Test
    fun report() {
        picture("people-report", standardShots + extremeShots.take(1)) { people ->
            OnvoSheet({}, SheetStyle.Fitted) {
                ReportForm(ReportState(ReportSubject.Post("1"), ReportReason.Harassment, author = people[1], blocks = true)) {}
            }
        }
    }

    @Test
    fun profileButtons() {
        picture("people-buttons") { people ->
            Column(Modifier.peopleColumn().padding(top = 60.dp), Arrangement.spacedBy(OnvoSpacing.md)) {
                for (person in people.take(5)) FollowButton(person, style = FollowStyle.Profile)
                IdentityAvatarButton(people[1], isAnonymous = false, {})
                IdentityAvatarButton(people[1], isAnonymous = true, {})
            }
        }
    }
}
