package me.onvo.feature.games.page

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.state.LoadState
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentList
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.GameText
import me.onvo.domain.games.GameViewer
import me.onvo.domain.games.MoreGames
import me.onvo.domain.rooms.Room
import me.onvo.feature.games.replies.GameRepliesScreen
import me.onvo.feature.games.replies.GameRepliesState
import me.onvo.feature.games.replies.RepliesState
import me.onvo.feature.games.replies.ReplyProblem
import me.onvo.navigation.LocalNavigator
import me.onvo.testkit.SampleImages
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.people.author
import me.onvo.testkit.samples.SampleGame
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Draws the pages with invented games into `build/shots`. */
class GamePageShots {
    private val now = Clock.System.now()

    private fun draw(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) {
        SampleImages.install()
        shoot(name, specs, theme = { s, c -> OnvoTheme(s.isDark, s.language) { c() } }) {
            CompositionLocalProvider(LocalNavigator provides FakeNavigator(), content = content)
        }
    }

    private fun page(
        name: String,
        specs: List<ShotSpec> = standardShots,
        scrolled: Int = 0,
        state: (language: String) -> GamePageState,
    ) = draw(name, specs) { GamePageScreen(state(LocalLanguage.current), {}, {}, {}, rememberScrollState(scrolled)) }

    private fun card(
        sample: SampleGame,
        language: String,
    ): Game {
        val creator = Samples.person(sample.creatorId)
        val shots =
            Samples.games
                .filter { it.id != sample.id }
                .take(4)
                .map { it.coverUrl }
        val story =
            "The storm took the road, the lighthouse and most of the map. Pick a car that still starts and find a way home " +
                "before the tide does.\n\nEvery race draws a new coast. Win together, lose loudly, and tell @${creator.username} what broke."
        val arabic =
            "أخذت العاصفة الطريق والمنارة ومعظم الخريطة. اختر سيارة ما زالت تعمل وابحث عن طريق العودة قبل أن يسبقك المد.\n\n" +
                "كل سباق يرسم ساحلا جديدا. افوزوا معا واخسروا بصوت عال."
        return Game(
            id = sample.id,
            version = 14,
            manifest =
                GameManifest(
                    title = sample.titleEn,
                    description = story,
                    category = GameCategory.entries.firstOrNull { it.wire == sample.category } ?: GameCategory.Adventure,
                    online = true,
                    capacity = sample.maxPlayers,
                    guests = false,
                    player = GamePlayerOptions(orientation = GamePlayerOptions.Orientation.Landscape),
                    images = (listOf(sample.coverUrl) + shots).toImmutableList(),
                    translations = persistentMapOf("ar" to GameText(sample.titleAr, arabic)),
                    languages = persistentListOf("en", "ar"),
                ),
            creator = creator.username,
            creatorProfile = GameCreator(creator.id, creator.name(language), creator.avatarUrl, isVerified = creator.isVerified),
            publishedAt = now - 3.days,
            plays = sample.plays,
            playersOnline = 214,
            ratingAverage = sample.rating,
            ratingCount = 2_318,
            ratingDistribution = persistentListOf(1_720, 402, 118, 41, 37),
            replyCount = 128,
        )
    }

    private fun comments(language: String): RepliesState {
        val people = Samples.people

        fun of(
            id: Int,
            person: Int,
            en: String,
            ar: String,
            stars: Int? = 5,
            likes: Int = 0,
            liked: Boolean = false,
            replies: Int = 0,
        ) = GameComment(
            id = "$id",
            body = if (language == "ar") ar else en,
            username = people[person].username,
            displayName = people[person].name(language),
            avatarUrl = people[person].avatarUrl,
            createdAt = now - (id * 47).minutes,
            stars = stars,
            likes = likes,
            liked = liked,
            replyCount = replies,
            mine = person == 0,
        )
        val list =
            listOf(
                of(
                    1,
                    2,
                    "Lost three friends on the bridge. Ten out of ten.",
                    "خسرت ثلاثة أصدقاء على الجسر. عشرة من عشرة.",
                    likes = 24,
                    liked = true,
                    replies = 2,
                ),
                of(
                    4,
                    5,
                    "The rain level is beautiful, but my phone gets warm after an hour.",
                    "مرحلة المطر جميلة، لكن هاتفي يسخن بعد ساعة.",
                    stars = 4,
                    likes = 3,
                ),
                of(
                    9,
                    0,
                    "Who wants to race tonight? @dayo you still owe me one.",
                    "من يريد سباقا الليلة؟ @dayo ما زلت مدينا لي بسباق.",
                    stars = null,
                ),
                of(20, 6, "Please add a garage!", "أضيفوا مرآبا من فضلكم!", stars = 3, likes = 1_204),
            )
        val answers =
            listOf(
                of(2, 3, "That bridge is on purpose. Sorry, not sorry.", "الجسر مقصود. آسفة، ولست آسفة.", likes = 9),
                of(3, 0, "I knew it.", "كنت أعرف ذلك."),
            )
        return RepliesState(
            GameDiscussion(
                "g-2",
                CommentList(list.toImmutableList(), isLoaded = true, hasMore = true),
                threads = persistentMapOf("1" to CommentList(answers.toImmutableList(), isLoaded = true)),
                openThreads = persistentSetOf("1"),
            ),
            me = Samples.me.author(language),
            creator = "lina.k",
            vote = 4,
        )
    }

    private fun full(language: String): GamePageState {
        val game = card(Samples.game("g-2"), language)
        return GamePageState(
            id = game.id,
            phase = GamePagePhase.Ready,
            game = game,
            me = Samples.me.author(language),
            viewer = GameViewer(rating = 4),
            creator = Samples.person("p-4").author(language),
            rooms =
                LoadState.Loaded(
                    persistentListOf(
                        Room("r1", if (language == "ar") "سباق الجمعة" else "Friday crew", 4, 2, 2, creatorCountry = "SE"),
                        Room("r2", "No brakes", 6, 5, 5, requiresApproval = true, creatorCountry = "JP"),
                        Room("r3", "Full house", 4, 4, 4),
                    ),
                ),
            more =
                MoreGames(
                    Samples.games
                        .drop(2)
                        .take(4)
                        .map { card(it, language) }
                        .toImmutableList(),
                    isFromCreator = true,
                ),
            replies = comments(language),
            downloadSize = 48_300_000,
        )
    }

    private fun quiet(language: String): GamePageState {
        val game =
            card(Samples.game("g-8"), language).copy(
                ratingAverage = null,
                ratingCount = 0,
                ratingDistribution = null,
                replyCount = 0,
                plays = 0,
                playersOnline = 0,
            )
        return GamePageState(
            id = game.id,
            phase = GamePagePhase.Ready,
            game = game.copy(manifest = game.manifest.copy(images = persistentListOf())),
            rooms = LoadState.Loaded(persistentListOf()),
            replies = RepliesState(GameDiscussion(game.id, CommentList(isLoaded = true))),
        )
    }

    @Test
    fun page() = page("game-page") { full(it) }

    @Test
    fun middle() = page("game-page-middle", scrolled = 1500) { full(it) }

    @Test
    fun end() = page("game-page-end", scrolled = 3400) { full(it) }

    @Test
    fun whole() =
        page("game-page-whole", listOf(ShotSpec(height = 3600, density = 1f), ShotSpec(height = 3600, density = 1f, language = "ar"))) {
            full(it)
        }

    @Test
    fun extremes() = page("game-page-x", extremeShots) { full(it) }

    @Test
    fun guest() =
        page("game-page-guest", listOf(ShotSpec(height = 2400, density = 1f), ShotSpec(height = 2400, density = 1f, isDark = false))) {
            quiet(it)
        }

    @Test
    fun creator() = page("game-page-creator", listOf(ShotSpec())) { full(it).copy(viewer = GameViewer(isCreator = true)) }

    @Test
    fun gone() = page("game-page-gone", listOf(ShotSpec())) { full(it).copy(phase = GamePagePhase.Gone) }

    @Test
    fun missing() = page("game-page-missing", listOf(ShotSpec())) { GamePageState("x", GamePagePhase.Gone) }

    @Test
    fun failed() = page("game-page-failed", listOf(ShotSpec(isDark = false))) { GamePageState("x", GamePagePhase.Failed(offline)) }

    @Test
    fun loading() = page("game-page-loading") { GamePageState("x") }

    @Test
    fun offline() = page("game-page-offline", listOf(ShotSpec())) { full(it).copy(isOnline = false) }

    @Test
    fun link() = page("game-page-link", listOf(ShotSpec(height = 1800, density = 1f))) {
        val id = "link_" + "a".repeat(40)
        full(
            it,
        ).copy(
            id = id,
            game = card(Samples.game("g-2"), it).copy(id = id),
            rooms = LoadState.Loaded(persistentListOf()),
            more = MoreGames(),
        )
    }

    @Test
    fun replies() = draw("game-replies") {
        val language = LocalLanguage.current
        GameRepliesScreen(
            GameRepliesState("g-2", comments(language), Samples.game("g-2").title(language), 128, highlighted = "4"),
            {},
            {},
            {},
        )
    }

    @Test
    fun writing() = draw("game-replies-writing", listOf(ShotSpec(), ShotSpec(isDark = false))) {
        val replies = comments(LocalLanguage.current)
        val parent =
            replies.discussion.comments.items
                .first()
        GameRepliesScreen(
            GameRepliesState(
                "g-2",
                replies.copy(draft = CommentDraft("Then I will build a boat. ".repeat(36), parent), problem = ReplyProblem.Failed(offline)),
                "Ruins of the Tide",
            ),
            {},
            {},
            {},
        )
    }

    @Test
    fun emptyReplies() = draw("game-replies-empty", listOf(ShotSpec(), ShotSpec(language = "ar"))) {
        GameRepliesScreen(GameRepliesState("g-2", RepliesState(GameDiscussion("g-2", CommentList(isLoaded = true)))), {}, {}, {})
    }

    @Test
    fun extremeReplies() = draw("game-replies-x", extremeShots) {
        GameRepliesScreen(GameRepliesState("g-2", comments(LocalLanguage.current), "Ruins of the Tide"), {}, {}, {})
    }
}
