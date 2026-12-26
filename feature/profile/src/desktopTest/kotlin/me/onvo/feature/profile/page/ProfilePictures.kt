package me.onvo.feature.profile.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.text.Strings
import me.onvo.domain.people.Profile
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.feature.profile.page.ProfileContract.Problem
import me.onvo.feature.profile.page.ProfileContract.State
import me.onvo.feature.profile.support.author
import me.onvo.feature.profile.support.inApp
import me.onvo.feature.profile.support.sampleGames
import me.onvo.feature.profile.support.samplePosts
import me.onvo.feature.profile.support.sampleProfile
import me.onvo.feature.profile.you.YouShortcuts
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of the profile page. They are written to build/shots. */
class ProfilePictures {
    private val allShots = standardShots + extremeShots
    private val twoShots = listOf(ShotSpec(), ShotSpec(isDark = false, language = "ar"))

    private fun own(language: String): State {
        val profile = sampleProfile(language)
        return State(
            target = ProfileTarget(profile.id, isRoot = true),
            profile = profile,
            me = profile.id,
            isMember = true,
            games = ProfileGames.of(sampleGames(language), profile.username),
            requests =
                Samples.people
                    .drop(3)
                    .take(2)
                    .map { it.author(language) }
                    .toImmutableList(),
        )
    }

    private fun other(language: String): State {
        val profile = sampleProfile(language, Samples.person("p-2"))
        val games = sampleGames(language, 3).map { it.copy(creator = profile.username) }
        return State(
            target = ProfileTarget(profile.username),
            profile = profile,
            me = "p-1",
            isMember = true,
            games = ProfileGames.of(games, profile.username),
            stories = ProfileStories(null, "1", areSeen = false),
        )
    }

    private fun room(state: State) = Presence(
        ProfileRoom(state.games.shown[1].id, hosting = true, Room("r", "Night run", capacity = 8, occupied = 3, playing = 3)),
        state.games.shown[1],
        isInside = false,
        isMember = true,
    )

    @Composable
    private fun Page(
        state: State,
        presence: Presence? = null,
        feed: PagedState<me.onvo.domain.posts.Post>? = state.profile?.let { samplePosts(it, Strings.language.value) },
        list: LazyListState = rememberLazyListState(),
    ) = ProfileScreen(
        state = state,
        feed = feed?.let { ProfileFeed(it) },
        presence = presence,
        parts =
            ProfileParts(
                scroll = rememberProfileScroll(list),
                onBack = if (state.target.isRoot) null else ({}),
                unread = 3,
                shortcuts = { if (state.isSelf) YouShortcuts({}, {}, it) else Box(it) },
            ),
        onIntent = {},
    )

    private fun shootPage(
        name: String,
        specs: List<ShotSpec> = twoShots,
        content: @Composable (language: String) -> Unit,
    ) = shoot(name, specs, theme = inApp) { content(Strings.language.value) }

    @Test
    fun theOwnProfile() {
        shootPage("profile-you", allShots) { Page(own(it)) }
    }

    @Test
    fun somebodyElseInARoom() {
        shootPage("profile-other", allShots) { language -> other(language).let { Page(it, room(it)) } }
    }

    @Test
    fun peopleLikeThisOneAfterAFollow() {
        shootPage("profile-similar") { language ->
            val people =
                Samples.people
                    .drop(2)
                    .take(5)
                    .map { it.author(language) }
                    .toImmutableList()
            Page(other(language).copy(suggested = SuggestedPeople(people, isSimilar = true), showsSuggested = true))
        }
    }

    @Test
    fun scrolledUnderTheBar() {
        shootPage("profile-scrolled") { Page(own(it), list = rememberLazyListState(2, 40)) }
        shootPage("profile-collapsed") { Page(other(it), room(other(it)), list = rememberLazyListState(0, 900)) }
    }

    @Test
    fun games() {
        shootPage("profile-games", allShots) { Page(own(it).copy(chosenTab = ProfileTab.Games), list = rememberLazyListState(1)) }
    }

    @Test
    fun closedAccounts() {
        shootPage("profile-private") { language ->
            val state = other(language)
            Page(state.copy(profile = state.profile?.copy(isPrivate = true), games = ProfileGames()))
        }
        shootPage("profile-blocked") { language ->
            val state = other(language)
            Page(state.copy(profile = state.profile?.copy(isBlocked = true), games = ProfileGames()))
        }
    }

    @Test
    fun nothingToShow() {
        val target = ProfileTarget("kaito")
        shootPage("profile-loading") { Page(State(target)) }
        shootPage("profile-opening") { Page(State(target, person = Samples.person("p-2").author(it))) }
        shootPage("profile-missing") { Page(State(target, problem = Problem.NotFound)) }
        shootPage("profile-suspended") { Page(State(target, problem = Problem.Closed("kaito", Profile.Status.Suspended))) }
        shootPage("profile-offline") { Page(State(target, problem = Problem.Failed(AppError.Network.NoConnection()))) }
    }

    @Test
    fun aNewAccount() {
        shootPage("profile-new") { language ->
            val profile = Profile(Samples.me.author(language).copy(avatarUrl = null, bio = null))
            Page(
                State(ProfileTarget(profile.id, isRoot = true), profile = profile, me = profile.id, isMember = true),
                feed = PagedState(persistentListOf(), PagedPhase.Loaded),
            )
        }
    }

    @Test
    fun veryLongNames() {
        shootPage("profile-long", listOf(ShotSpec(), ShotSpec(width = 320, height = 640, fontScale = 1.5f))) { language ->
            val state = other(language)
            val profile = state.profile ?: return@shootPage
            val author =
                profile.author.copy(
                    displayName = "Maximiliana Alexandrovna von Habsburg-Lothringen the Third",
                    username = "maximiliana_alexandrovna_habsburg",
                    badges = persistentListOf("crown", "arcade"),
                )
            Page(state.copy(profile = profile.copy(author = author)))
        }
    }
}
