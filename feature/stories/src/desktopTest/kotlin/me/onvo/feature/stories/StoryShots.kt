package me.onvo.feature.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.lang.reflect.Proxy
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment
import me.onvo.domain.stories.StoryPerson
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.StoryViewer
import me.onvo.feature.stories.row.StoryRowExits
import me.onvo.feature.stories.row.StoryRowScreen
import me.onvo.feature.stories.row.StoryRowState
import me.onvo.feature.stories.sheets.ActivitySheet
import me.onvo.feature.stories.sheets.ActivityState
import me.onvo.feature.stories.sheets.CaptionSheet
import me.onvo.feature.stories.sheets.CaptionState
import me.onvo.feature.stories.sheets.CommentsExits
import me.onvo.feature.stories.sheets.CommentsSheet
import me.onvo.feature.stories.sheets.CommentsState
import me.onvo.feature.stories.sheets.PendingComment
import me.onvo.feature.stories.sheets.StoryMenuFacts
import me.onvo.feature.stories.sheets.StoryMenuSheet
import me.onvo.feature.stories.viewer.LocalStoryDoor
import me.onvo.feature.stories.viewer.StoryAbsence
import me.onvo.feature.stories.viewer.StoryDoor
import me.onvo.feature.stories.viewer.StoryExits
import me.onvo.feature.stories.viewer.StoryMotion
import me.onvo.feature.stories.viewer.StoryPause
import me.onvo.feature.stories.viewer.StoryPlayback
import me.onvo.feature.stories.viewer.StoryScreen
import me.onvo.feature.stories.viewer.StoryStop
import me.onvo.feature.stories.viewer.StoryViewerState
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.testkit.SampleImages
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.samples.SamplePerson
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every state in `build/shots`. */
class StoryShots {
    @BeforeTest
    fun install() = SampleImages.install()

    private val now = Clock.System.now()

    private fun SamplePerson.author(language: String) = Author(id, username, name(language), avatarUrl)

    private fun story(
        id: String,
        person: SamplePerson,
        language: String,
        photo: String? = null,
        caption: String? = null,
        game: GameRef? = null,
        change: Story.() -> Story = { this },
    ) = Story(
        id = id,
        user = person.author(language),
        imageUrl = photo,
        game = game,
        caption = caption,
        createdAt = now - 3.hours,
        expiresAt = now + 21.hours,
    ).change()

    private fun state(
        story: Story,
        me: SamplePerson? = Samples.me,
        language: String = "en",
        change: StoryViewerState.() -> StoryViewerState = { this },
    ): StoryViewerState {
        val order =
            listOf(
                StoryStop("before", story.user.id),
                StoryStop(story.id, story.user.id),
                StoryStop("after", story.user.id),
                StoryStop("n", "p-7"),
            )
        val playback =
            StoryPlayback(
                order.toImmutableList(),
                index = 1,
                isReady = true,
                pauses = persistentSetOf(StoryPause.Button),
            )
        return StoryViewerState(me?.author(language), playback, stories = persistentMapOf(story.id to story), after = order.last()).change()
    }

    private fun viewer(
        name: String,
        specs: List<ShotSpec> = standardShots,
        build: (String) -> StoryViewerState,
    ) = shoot(
        name,
        specs,
        theme = { spec, content -> OnvoTheme(isDark = true, language = spec.language) { content() } },
    ) {
        val language = me.onvo.design.theme.LocalLanguage.current
        val scope = rememberCoroutineScope()
        val motion = remember { StoryMotion(scope, isReduced = false, StoryDoor(), startsOpen = true) }
        StoryScreen(build(language), motion, { 0L }, {}, StoryExits()) { _, _ -> }
    }

    private val phones = listOf(ShotSpec(), ShotSpec(language = "ar"))
    private val large = listOf(ShotSpec(fontScale = 2f))
    private val street = Samples.photos[0]
    private val words = Samples.people[1]
    private val rtl = "ليلة طويلة في المدينة، ومقهى صغير لا يغلق أبدا."

    private fun words(
        language: String,
        en: String,
        ar: String = rtl,
    ) = if (language == "ar") ar else en

    @Test
    fun photo() {
        viewer("viewer-photo", phones) { l ->
            state(story("a", words, l, street, words(l, "Night market with the crew")) { copy(likes = 12, liked = true) }, language = l)
        }
        viewer(
            "viewer-photo-large",
            large,
        ) { l -> state(story("a", words, l, street, "Night market with the crew") { copy(likes = 1_240) }) }
    }

    @Test
    fun `wide windows`() {
        val wide = { l: String ->
            state(story("a", words, l, street, words(l, "Night market with the crew")) { copy(likes = 12) }, language = l)
        }
        viewer("viewer-tablet", listOf(ShotSpec(1280, 800, 1.5f)), wide)
        viewer("viewer-side", listOf(ShotSpec(900, 412), ShotSpec(900, 412, language = "ar")), wide)
    }

    @Test
    fun `own story`() = viewer("viewer-own", phones) { l ->
        state(
            story("a", Samples.me, l, Samples.photos[1], words(l, "Day one on the island\n@kaito onvo.test/maps")) {
                copy(likes = 48, views = 1_312)
            },
            language = l,
        )
    }.let {}

    @Test
    fun `words alone`() {
        viewer(
            "viewer-words",
            phones,
        ) { l -> state(story("a", Samples.people[3], l, null, words(l, "Who is up for a game tonight?")), language = l) }
        val long = List(9) { "This is a long caption that somebody wrote about an evening with friends." }.joinToString(" ")
        viewer("viewer-long", listOf(ShotSpec())) { l -> state(story("a", Samples.people[6], l, Samples.photos[2], long), language = l) }
    }

    @Test
    fun `guest, ended and lost`() {
        viewer("viewer-guest", phones) { l -> state(story("a", words, l, Samples.photos[3], null), me = null, language = l) }
        viewer("viewer-ended", listOf(ShotSpec())) { l ->
            state(story("a", Samples.me, l, street, "Night market")) { copy(over = persistentSetOf("a")) }
        }
        for (absence in StoryAbsence.entries) {
            viewer("viewer-${absence.name.lowercase()}", listOf(ShotSpec())) {
                StoryViewerState(absence = absence)
            }
        }
    }

    @Test
    fun `writing an answer`() = viewer("viewer-reply", listOf(ShotSpec())) { l ->
        state(story("a", words, l, street, "Night market with the crew")) {
            copy(
                drafts =
                    persistentMapOf(
                        "a" to "Save me a seat, I am ten minutes away!",
                    ),
            )
        }
    }.let {}

    // The row

    private fun person(
        index: Int,
        language: String,
        isSeen: Boolean = false,
        game: GameShareKind? = null,
    ): StoryPerson {
        val sample = Samples.people[index]
        val ref = game?.let { GameRef("g-1", it, title = "Rally Bay") }
        return StoryPerson(
            sample.author(language),
            persistentListOf(
                story("s$index", sample, language, street, game = ref) {
                    copy(seen = isSeen)
                },
            ),
        )
    }

    private fun row(
        name: String,
        specs: List<ShotSpec> = standardShots.map { it.copy(height = 180) },
        build: (String) -> StoryRowState,
    ) = shoot(name, specs, theme = { spec, content -> OnvoTheme(spec.isDark, spec.language) { content() } }) {
        Page { StoryRowScreen(build(me.onvo.design.theme.LocalLanguage.current), {}, StoryRowExits()) }
    }

    @Composable
    private fun Page(content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas).padding(top = 24.dp), Alignment.TopStart) {
            CompositionLocalProvider(LocalStoryDoor provides remember { StoryDoor() }) { content() }
        }

    @Test
    fun row() {
        val full = { l: String ->
            StoryRowState(
                me = Samples.me.author(l),
                others =
                    persistentListOf(
                        person(1, l),
                        person(3, l, game = GameShareKind.Room),
                        person(6, l, game = GameShareKind.Game),
                        person(5, l, isSeen = true),
                    ),
                muted = persistentListOf(person(7, l)),
                isLoaded = true,
            )
        }
        row("row", build = full)
        row("row-large", listOf(ShotSpec(height = 260, fontScale = 2f)), full)
        row("row-own") { l -> full(l).copy(own = person(0, l), canAdd = true) }
        row("row-sending", listOf(ShotSpec(height = 180))) { l -> full(l).copy(own = person(0, l), publishing = StoryPublishing.Sharing) }
        row(
            "row-first",
            listOf(ShotSpec(height = 180), ShotSpec(height = 180, language = "ar")),
        ) { l -> StoryRowState(Samples.me.author(l), isLoaded = true) }
        row("row-loading", listOf(ShotSpec(height = 180))) { l -> StoryRowState(Samples.me.author(l)) }
        row("row-failed", listOf(ShotSpec(height = 180))) { l -> StoryRowState(Samples.me.author(l), hasFailed = true) }
    }

    // The sheets

    private val nowhere =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Navigator::class.java)) { _, method, _ -> error(method.name) } as Navigator

    private fun sheet(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable androidx.compose.foundation.layout.ColumnScope.(String) -> Unit,
    ) = shoot(name, specs, theme = { spec, inside -> OnvoTheme(spec.isDark, spec.language) { inside() } }) {
        CompositionLocalProvider(LocalNavigator provides nowhere) {
            Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet)) { content(me.onvo.design.theme.LocalLanguage.current) }
        }
    }

    private fun comment(
        id: String,
        person: SamplePerson,
        language: String,
        body: String,
        at: Instant = now - 12.minutes,
        likes: Int = 0,
    ) = StoryComment(id, person.author(language), body, at, likes, liked = likes > 5)

    @Test
    fun comments() {
        val build = { l: String ->
            val own = story("a", Samples.me, l, street, "Night market")
            val rows =
                persistentListOf(
                    comment(
                        "1",
                        Samples.people[1],
                        l,
                        words(l, "That ramen place is the best one in town, take me with you next time @nora"),
                        likes = 14,
                    ).copy(
                        replies =
                            persistentListOf(
                                comment("2", Samples.me, l, words(l, "Friday, eight o'clock!"), likes = 2),
                                comment("3", Samples.people[4], l, words(l, "Count me in")),
                            ),
                    ),
                    comment("4", Samples.people[6], l, words(l, "Where is this?")),
                    StoryComment("5", Author.Guest, words(l, "Love the lights"), now - 3.hours, isAnonymous = true),
                )
            own to
                CommentsState(
                    me = Samples.me.author(l),
                    comments = LoadState.Loaded(rows),
                    pending = persistentListOf(PendingComment(1, words(l, "On my way"), null, false, now, hasFailed = true)),
                    target = rows.last(),
                    draft = words(l, "Shibuya, behind the station"),
                )
        }
        sheet("comments") { l -> build(l).let { (story, state) -> CommentsSheet(story, state, {}, CommentsExits()) } }
        sheet("comments-large", large) { l -> build(l).let { (story, state) -> CommentsSheet(story, state, {}, CommentsExits()) } }
        sheet("comments-empty", listOf(ShotSpec())) { l ->
            CommentsSheet(story("a", words, l), CommentsState(comments = LoadState.Loaded(persistentListOf())), {}, CommentsExits())
        }
        sheet("comments-failed", listOf(ShotSpec())) { l ->
            CommentsSheet(story("a", words, l), CommentsState(Samples.me.author(l), LoadState.Failed(AppError.Network.NoConnection())), {
            }, CommentsExits())
        }
    }

    @Test
    fun activity() {
        val build = { l: String ->
            val viewers =
                Samples.people.drop(1).mapIndexed { index, person ->
                    StoryViewer(
                        person.author(l),
                        index % 3 == 0,
                        now - (index * 7).minutes,
                    )
                }
            ActivityState(
                story("a", Samples.me, l, street) { copy(views = 23, likes = 3) },
                viewers = LoadState.Loaded((viewers + StoryViewer(null, false, now - 2.hours)).toImmutableList()),
            )
        }
        sheet("activity") { l -> ActivitySheet(build(l), {}, {}, {}) }
        sheet("activity-empty", listOf(ShotSpec())) { l ->
            ActivitySheet(ActivityState(story("a", Samples.me, l), viewers = LoadState.Loaded(persistentListOf())), {}, {}, {})
        }
    }

    @Test
    fun `menus and caption`() {
        sheet("menu") { l -> StoryMenuSheet(story("a", words, l), StoryMenuFacts(isOwn = false, isOver = false, isMember = true)) {} }
        sheet("menu-own") { l ->
            StoryMenuSheet(
                story("a", Samples.me, l),
                StoryMenuFacts(true, isOver = false, isMember = true, canAdd = true, canManage = true, hasPicture = true),
            ) {
            }
        }
        sheet("caption") { l ->
            CaptionSheet(CaptionState("Old", "https://onvo.test/games/1", words(l, "Night market with the crew"), hasFailed = true), {
            }, focusesOnAppear = false)
        }
    }
}
