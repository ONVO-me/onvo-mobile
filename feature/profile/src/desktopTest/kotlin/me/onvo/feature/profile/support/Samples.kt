package me.onvo.feature.profile.support

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.people.Author
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.posts.Post
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.samples.SampleGame
import me.onvo.testkit.samples.SamplePerson
import me.onvo.testkit.samples.Samples

/** The app around a picture. */
val inApp: @Composable (ShotSpec, @Composable () -> Unit) -> Unit = { spec, content ->
    OnvoTheme(spec.isDark, spec.language) {
        CompositionLocalProvider(LocalNavigator provides FakeNavigator()) { content() }
    }
}

fun SamplePerson.author(language: String) = Author(
    id = id,
    username = username,
    displayName = name(language),
    avatarUrl = avatarUrl,
    isVerified = isVerified,
    bio = bio(language).ifEmpty { null },
    isFollowing = false,
)

fun SampleGame.game(
    language: String,
    creator: SamplePerson,
    isPinned: Boolean = false,
) = Game(
    id = id,
    version = 1,
    manifest =
        GameManifest(
            title = title(language),
            description = tagline(language),
            category = GameCategory.entries.firstOrNull { it.name.equals(category, ignoreCase = true) } ?: GameCategory.Other,
            capacity = maxPlayers,
            images = persistentListOf(coverUrl),
        ),
    creator = creator.username,
    creatorProfile = GameCreator(creator.id, creator.name(language), creator.avatarUrl),
    pinned = isPinned,
    plays = plays,
    ratingAverage = rating,
    ratingCount = 120,
    playersOnline = 14,
)

fun sampleGames(
    language: String,
    count: Int = 5,
) = Samples.games
    .take(count)
    .mapIndexed { index, game -> game.game(language, Samples.me, isPinned = index == 0) }
    .toImmutableList()

fun sampleProfile(
    language: String,
    person: SamplePerson = Samples.me,
) = Profile(
    author =
        person.author(language).copy(
            bio =
                if (language == "ar") {
                    "${person.bio(language)} مع @kaito. العب على https://rally.onvo.test"
                } else {
                    "${person.bio(language)} with @kaito. Play at https://rally.onvo.test"
                },
            membershipBadge = "creator",
            country = "JO",
        ),
    country = "JO",
    counts = Profile.Counts(followers = 12_840, following = 204, posts = 57),
    links =
        persistentListOf(
            ProfileLink("1", LinkType.Instagram, "https://instagram.com/${person.username}"),
            ProfileLink("2", LinkType.YouTube, "https://youtube.com/@${person.username}"),
            ProfileLink("3", LinkType.GitHub, "https://github.com/${person.username}"),
        ),
)

fun samplePosts(
    profile: Profile,
    language: String,
) = PagedState(
    items =
        listOf(
            if (language ==
                "ar"
            ) {
                "النسخة الجديدة من خليج الرالي صارت جاهزة. من يلعب الليلة؟"
            } else {
                "The new Rally Bay build is up. Who is in tonight?"
            },
            if (language == "ar") "أضفت أمطارا وطريقا ساحليا أطول." else "I added rain and a longer coast road.",
        ).mapIndexed { index, text ->
            Post(
                id = "s$index",
                body = text,
                author = profile.author,
                counts = Post.Counts(likes = 214 - index * 90, replies = 18, reposts = 7),
                createdAt = Clock.System.now() - (index * 20 + 2).hours,
            )
        }.toImmutableList(),
    phase = PagedPhase.Loaded,
)
