package me.onvo.feature.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import java.io.File
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.core.text.Strings
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryPlaces
import me.onvo.domain.stories.StoryProblem
import me.onvo.feature.compose.logic.PostLength
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.outbox.OutboxBar
import me.onvo.feature.compose.outbox.OutboxState
import me.onvo.feature.compose.picture.encodeJpeg
import me.onvo.feature.compose.post.Attachment
import me.onvo.feature.compose.post.ComposeScreen
import me.onvo.feature.compose.post.ComposeState
import me.onvo.feature.compose.post.DraftRow
import me.onvo.feature.compose.post.QuotedCard
import me.onvo.feature.compose.story.InkEditor
import me.onvo.feature.compose.story.InkLine
import me.onvo.feature.compose.story.SavedStory
import me.onvo.feature.compose.story.Sticker
import me.onvo.feature.compose.story.StoryBackground
import me.onvo.feature.compose.story.StoryComposerScreen
import me.onvo.feature.compose.story.StoryDecor
import me.onvo.feature.compose.story.StoryPhoto
import me.onvo.feature.compose.story.StoryRoll
import me.onvo.feature.compose.story.StoryStage
import me.onvo.feature.compose.story.StoryState
import me.onvo.feature.compose.story.TextStickerEditor
import me.onvo.feature.compose.story.rememberStoryPainter
import me.onvo.feature.compose.story.rememberStoryType
import me.onvo.testkit.SampleImages
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of the composers, for looking at them. */
class ComposeShots {
    private val language get() = Strings.language.value
    private val mia get() = Samples.people.first().let { Author(it.id, it.username, it.name(language), it.avatarUrl, isVerified = true) }
    private val game get() =
        Samples.games.first().let {
            GameRef(it.id, GameShareKind.Invite, title = it.title(language), image = it.coverUrl, creator = "mia")
        }

    private fun take(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, inner ->
        Strings.setLanguage(spec.language)
        OnvoTheme(spec.isDark, spec.language) { inner() }
    }) { content() }

    private fun words(
        en: String,
        ar: String,
    ) = if (language == "ar") ar else en

    @Composable
    private fun Post(state: ComposeState) = ComposeScreen(
        state.copy(me = mia, isLoading = false, space = PostLength.space(state.text)),
        {},
        {},
        {},
        {},
        {},
    )

    @Test
    fun empty() {
        take("post-empty") { Post(ComposeState()) }
    }

    @Test
    fun game() {
        take("post-game", standardShots + extremeShots) {
            Post(
                ComposeState(
                    text =
                        words(
                            "Anyone up for a round tonight? I finally beat the last level.",
                            "من يريد اللعب الليلة؟ أنهيت المرحلة الأخيرة أخيرًا.",
                        ),
                    attachment = Attachment.Game(game),
                    canPost = true,
                ),
            )
        }
    }

    @Test
    fun photo() {
        val file = photoFile("street")
        take("post-photo") {
            Post(
                ComposeState(
                    text = words("Lights on the way home", "أضواء في طريق العودة"),
                    attachment = Attachment.Picture(file.path, SavedCard.Picture.Look.Photo, 0.8f),
                    canPost = true,
                    isRestored = true,
                ),
            )
        }
    }

    @Test
    fun movie() {
        take("post-movie", standardShots.take(2)) {
            Post(
                ComposeState(
                    attachment = Attachment.Catalog(CatalogPick("1", "Spirited Away", "2001", Samples.photos[1], CatalogKind.Movie)),
                    canPost = true,
                ),
            )
        }
    }

    @Test
    fun problems() {
        take("post-over", standardShots) {
            Post(ComposeState(text = words("So long. ", "نص طويل. ").repeat(130), problem = PublishProblem.TooFast))
        }
        take("post-plan", standardShots.take(1)) { Post(ComposeState(text = "Hi", problem = PublishProblem.StorageFull, canPost = true)) }
    }

    @Test
    fun quote() {
        val other = Samples.people[1].let { Author(it.id, it.username, it.nameEn, it.avatarUrl) }
        take("post-quote") {
            Post(
                ComposeState(
                    text = words("This is the way.", "هذا هو الطريق."),
                    quote = QuotedCard(other, "Small games with friends beat big games alone."),
                    drafts = persistentListOf(DraftRow("1", "Old", 0, Attachment.None, false, PublishProblem.TooFast)),
                    canPost = true,
                ),
            )
        }
    }

    @Test
    fun outbox() {
        take("outbox", standardShots) {
            androidx.compose.foundation.layout.Column {
                for (state in listOf(
                    OutboxState.Sending(0.6f),
                    OutboxState.Sending(null),
                    OutboxState.Waiting(1),
                    OutboxState.PostFailed("1", PublishProblem.RoomGone),
                    OutboxState.PostFailed("1", PublishProblem.TooFast),
                    OutboxState.StoryFailed("1", StoryProblem.Limit),
                )) {
                    OutboxBar(state, {})
                }
            }
        }
    }

    // Stories

    private fun photoFile(name: String): File {
        val image = SampleImages.bitmap(Samples.photos.first { name in it }).asComposeImageBitmap()
        return File("build/shots/files/$name.jpg")
            .apply {
                parentFile.mkdirs()
                writeBytes(image.encodeJpeg())
            }.absoluteFile
    }

    private fun photo(name: String): ImageBitmap = SampleImages.bitmap(Samples.photos.first { name in it }).asComposeImageBitmap()

    private val decor get() =
        StoryDecor(
            stickers =
                listOf(
                    Sticker("1", Sticker.Kind.Text, words("Night walk", "نزهة ليلية"), y = 0.24f, rotation = 352f),
                    Sticker("2", Sticker.Kind.Mention, "mia", tint = Sticker.Tint.Lemon, x = 0.3f, y = 0.36f),
                    Sticker(
                        "3",
                        Sticker.Kind.Song,
                        "Golden Hour",
                        "Kacey Musgraves",
                        Samples.photos[1],
                        x = 0.55f,
                        y = 0.5f,
                        rotation = 4f,
                    ),
                    Sticker("4", Sticker.Kind.Link, "onvo.me/games", "https://onvo.me/games", x = 0.65f, y = 0.62f),
                ),
            ink =
                listOf(
                    InkLine(
                        Sticker.Tint.Coral,
                        9f,
                        List(60) { i ->
                            if (i % 2 ==
                                0
                            ) {
                                0.2f + i / 100f
                            } else {
                                0.3f + 0.015f * kotlin.math.sin(i / 3f)
                            }
                        },
                    ),
                ),
        )

    private fun ready() = StoryState(me = mia, isLoading = false, places = StoryPlaces(live = 0, limit = 1))

    @Composable
    private fun Story(state: StoryState) =
        StoryComposerScreen(state, rememberStoryPainter(), {}, {}, {}, { File("build/shots/files/$it.jpg").absolutePath })

    @Test
    fun storyStart() {
        take("story-start", standardShots + extremeShots) { Story(ready()) }
    }

    @Test
    fun storyPhotos() {
        for (name in listOf("street", "island", "ramen")) photoFile(name)
        val covers = persistentMapOf(Samples.photos[1] to photo("island"))
        take("story-photos", standardShots + extremeShots) {
            val photos =
                listOf(
                    "street",
                    "island",
                    "ramen",
                ).map { StoryPhoto(it, words("Golden hour", "الساعة الذهبية"), ratio = 1f, decor = decor) }
            Story(
                ready().copy(
                    roll = StoryRoll(photos, "street"),
                    photo = photo("street"),
                    covers = covers,
                    places = StoryPlaces(2, 20, 3),
                    days = 2,
                ),
            )
        }
    }

    @Test
    fun storyWords() {
        take("story-words") {
            Story(
                ready().copy(
                    kind = SavedStory.Kind.Text,
                    background = StoryBackground.Dusk,
                    words = words("New high score. Who is next?", "رقم قياسي جديد. من التالي؟"),
                    problem = StoryProblem.TooMany(1),
                ),
            )
        }
    }

    @Test
    fun storyGame() {
        take("story-game") { Story(ready().copy(kind = SavedStory.Kind.Game, game = game, words = words("Join me", "انضم إلي"))) }
    }

    @Test
    fun storyEditors() {
        take("story-text-editor") {
            TextStickerEditor(
                Sticker(
                    "1",
                    Sticker.Kind.Text,
                    words("Night walk", "نزهة ليلية"),
                    hasPlate = true,
                    tint = Sticker.Tint.Sky,
                ),
                rememberStoryType(),
                {
                },
            )
        }
        take("story-ink-editor", standardShots.take(1)) {
            val painter = rememberStoryPainter()
            val state = ready().copy(kind = SavedStory.Kind.Text, background = StoryBackground.Ocean)
            InkEditor(decor.ink, painter, {}) { StoryStage(state, painter, {}, {}, it, showsWords = false, showsInk = false) }
        }
    }
}
