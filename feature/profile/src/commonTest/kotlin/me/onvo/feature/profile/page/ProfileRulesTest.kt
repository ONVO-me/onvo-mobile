package me.onvo.feature.profile.page

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.stories.Story

class ProfileRulesTest {
    private fun game(
        id: String,
        creator: String = "sana",
        plays: Int = 5,
        images: List<String> = listOf("1.webp", "2.webp"),
        pinned: Boolean = false,
    ) = Game(
        id = id,
        version = 1,
        manifest = GameManifest(title = id, category = GameCategory.Racing, images = images.toImmutableList()),
        creator = creator,
        creatorProfile = GameCreator("4"),
        pinned = pinned,
        plays = plays,
    )

    private val sana = Profile(Author("4", "sana"))

    private fun band(
        profile: Profile,
        games: List<Game>,
    ) = ProfileBand.of(profile, profile.access(isSelf = false), games)

    @Test
    fun tabsNeedSomethingToShow() {
        assertEquals(ProfileTab.entries.toList(), ProfileTab.shown(isSelf = true, games = 2).toList())
        assertEquals(listOf(ProfileTab.Posts, ProfileTab.Answers), ProfileTab.shown(isSelf = false, games = 0).toList())
    }

    @Test
    fun thePinnedGameIsFirstAndGamesOfOthersDoNotCount() {
        val games = ProfileGames.of(listOf(game("a"), game("b", pinned = true), game("c", "maya", plays = 90)), "SANA")
        assertEquals(listOf("b", "a"), games.shown.map(Game::id))
        assertEquals(10, games.plays)
        assertEquals("b", games.pinned)
    }

    @Test
    fun theArtFollowsTheChoiceOfThePerson() {
        val games = listOf(game("bare", images = emptyList()), game("a"))
        assertEquals(ProfileBand.OfGame("a", "2.webp"), band(sana, games))
        assertEquals(ProfileBand.OfGame("one", "1.webp"), band(sana, listOf(game("one", images = listOf("1.webp")))))
        assertEquals(ProfileBand.Face, band(sana, emptyList()))
        assertEquals(ProfileBand.None, band(sana.copy(header = ProfileHeader.None), games))
        assertEquals(ProfileBand.Picture("h.webp"), band(sana.copy(header = ProfileHeader.Image, headerUrl = "h.webp"), games))
        assertEquals(ProfileBand.Face, band(sana.copy(header = ProfileHeader.Image), games))
        assertEquals(ProfileBand.None, band(sana.copy(isPrivate = true), games))
        assertEquals(ProfileBand.None, band(sana.copy(isBlocked = true), games))
    }

    @Test
    fun theArtIsNeitherAStripeNorHalfOfATablet() {
        assertEquals(136.dp, ProfileBand.height(320.dp))
        assertEquals(208.dp, ProfileBand.height(1024.dp))
    }

    private val now = Instant.parse("2026-12-20T12:00:00Z")

    private fun story(
        id: String,
        of: String = "4",
        seen: Boolean = false,
        at: String = "2026-12-20T10:00:00Z",
    ) = Story(id, Author(of, "x"), createdAt = Instant.parse(at), expiresAt = Instant.parse("2026-12-21T10:00:00Z"), seen = seen)

    @Test
    fun severalStoriesBeginWithTheFirstNewOne() {
        val tray = listOf(story("10"), story("9"), story("3", of = "5"), story("8", seen = true, at = "2026-12-20T09:00:00Z"))
        assertEquals(ProfileStories(listOf("8", "9", "10"), "9", areSeen = false), ProfileStories.of("4", tray, "10", now))
        assertNull(ProfileStories.of("4", tray, null, now + 2.days))
    }

    @Test
    fun watchedStoriesPlayAgainFromTheOldest() {
        val watched = listOf(story("9", seen = true), story("8", seen = true))
        assertEquals(ProfileStories(listOf("8", "9"), "8", areSeen = true), ProfileStories.of("4", watched, null, now))
    }

    @Test
    fun aStoryThatOnlyTheProfileKnowsStillOpens() {
        assertEquals(ProfileStories(null, "20", areSeen = false), ProfileStories.of("6", emptyList(), "20", now))
        assertNull(ProfileStories.of("6", emptyList(), null, now))
    }
}
