package me.onvo.feature.compose.story

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryTray
import me.onvo.feature.compose.FakeGames
import me.onvo.feature.compose.FakeSession
import me.onvo.feature.compose.FakeStories
import me.onvo.feature.compose.Mia
import me.onvo.feature.compose.game
import me.onvo.feature.compose.newFolder
import me.onvo.feature.compose.outbox.StoryOutbox
import me.onvo.feature.compose.picture.decodePicture
import me.onvo.feature.compose.picture.encodeJpeg
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.storyShelf
import me.onvo.navigation.Handover
import me.onvo.navigation.StoryDraft

@OptIn(ExperimentalCoroutinesApi::class)
class StoryComposerViewModelTest {
    private val folder = newFolder()
    private val reopened = Handover<String>()
    private val painter =
        StoryPainter(
            TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr),
            StoryType(TextStyle(), TextStyle(), TextStyle(), TextStyle()),
        )

    @AfterTest
    fun after() = Dispatchers.resetMain()

    private fun test(run: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        run()
    }

    private fun TestScope.shelf() = storyShelf(StandardTestDispatcher(testScheduler), folder)

    private fun TestScope.opened(
        stories: FakeStories = FakeStories(),
        isPlus: Boolean = false,
        draft: StoryDraft = StoryDraft(),
        shelf: Shelf<SavedStory> = shelf(),
    ): StoryComposerViewModel {
        val session = FakeSession(isPlus = isPlus)
        val model =
            StoryComposerViewModel(
                shelf,
                StoryOutbox(shelf, stories, session, backgroundScope, {}),
                stories,
                FakeGames(game()),
                session,
                { null },
                reopened,
                backgroundScope,
                StandardTestDispatcher(testScheduler),
            )
        model.onIntent(StoryIntent.Open(draft))
        runCurrent()
        return model
    }

    /** Red on the left, blue on the right. */
    private fun photo(): suspend () -> ByteArray? = {
        val image = ImageBitmap(1080, 960)
        val canvas = Canvas(image)
        canvas.drawRect(0f, 0f, 540f, 960f, Paint().apply { color = Color.Red })
        canvas.drawRect(540f, 0f, 1080f, 960f, Paint().apply { color = Color.Blue })
        image.encodeJpeg(100)
    }

    private val live = Story("7", Mia)

    @Test
    fun `without a plan there is one place`() = test {
        val model = opened()
        assertEquals(1, model.state.value.room)
        model.onIntent(StoryIntent.AddPhotos(listOf(photo(), photo())))
        assertEquals(1, model.state.value.arriving)
        runCurrent()
        assertEquals(1, model.state.value.roll.count)
        assertEquals(0, model.state.value.room)
        assertNotNull(model.state.value.photo)
        assertTrue(model.state.value.canShare)
    }

    @Test
    fun `several photos go out together`() = test {
        val stories = FakeStories()
        val model = opened(stories, isPlus = true)
        model.onIntent(StoryIntent.Write("Hi"))
        model.onIntent(StoryIntent.AddPhotos(listOf(photo(), photo())))
        runCurrent()
        assertEquals(
            listOf("Hi", ""),
            model.state.value.roll.photos
                .map { it.caption },
        )
        model.onIntent(StoryIntent.ChooseDays(3))
        model.onIntent(StoryIntent.Share(painter))
        advanceTimeBy(100)
        val parcel = stories.parcels.single()
        assertEquals(3, parcel.days)
        val frames = assertIs<StoryParcel.Content.Pictures>(parcel.content).frames
        assertEquals(listOf("Hi", null), frames.map { it.caption })
    }

    @Test
    fun `the picture shows the part in the frame`() = test {
        val stories = FakeStories(answers = mutableListOf(StoryPublishResult.Failed(StoryProblem.Other)))
        val model = opened(stories)
        model.onIntent(StoryIntent.AddPhotos(listOf(photo())))
        runCurrent()
        // Far to the left: the right half of the photo comes into the frame.
        model.onIntent(StoryIntent.Frame(dx = -5f, dy = 0f, zoom = 1f, atX = 0.5f, atY = 0.5f))
        model.onIntent(StoryIntent.Share(painter))
        advanceTimeBy(100)
        val frame = (stories.parcels.single().content as StoryParcel.Content.Pictures).frames.single()
        val picture = assertNotNull(decodePicture(assertNotNull(frame.picture()), 4000))
        assertEquals(1080 to 1920, picture.width to picture.height)
        val pixel = picture.toPixelMap()[540, 960]
        assertTrue(pixel.blue > 0.8f && pixel.red < 0.2f, "$pixel")
    }

    @Test
    fun `the live story is only replaced after a question`() = test {
        val stories = FakeStories(StoryTray(stories = persistentListOf(live), isLoaded = true))
        val model = opened(stories)
        model.onIntent(StoryIntent.ChooseKind(SavedStory.Kind.Text))
        model.onIntent(StoryIntent.Write("New"))
        model.onIntent(StoryIntent.Share(painter))
        runCurrent()
        assertTrue(model.state.value.asksAboutReplacing)
        assertEquals(0, stories.parcels.size)
        model.onIntent(StoryIntent.ReplaceLive(painter))
        advanceTimeBy(100)
        assertEquals("7", stories.parcels.single().replaces)
    }

    @Test
    fun `a game comes as a card`() = test {
        val stories = FakeStories()
        val model = opened(stories, draft = StoryDraft(gameId = "pixel-run"))
        assertEquals(SavedStory.Kind.Game, model.state.value.kind)
        assertEquals(
            "Pixel Run",
            model.state.value.game
                ?.title,
        )
        model.onIntent(StoryIntent.Share(painter))
        advanceTimeBy(100)
        assertEquals("pixel-run", assertIs<StoryParcel.Content.Game>(stories.parcels.single().content).share.id)
    }

    @Test
    fun `a game chosen on the first page becomes the story`() = test {
        val model = opened()
        model.onIntent(
            StoryIntent.PickGame(
                me.onvo.domain.games
                    .GameRef("pixel-run"),
            ),
        )
        runCurrent()
        assertEquals(SavedStory.Kind.Game, model.state.value.kind)
        assertEquals(
            "Pixel Run",
            model.state.value.game
                ?.title,
        )
    }

    @Test
    fun `a photo names a game and keeps its picture`() = test {
        val model = opened()
        model.onIntent(StoryIntent.AddPhotos(listOf(photo())))
        runCurrent()
        model.onIntent(
            StoryIntent.PickGame(
                me.onvo.domain.games
                    .GameRef("pixel-run"),
            ),
        )
        assertEquals(SavedStory.Kind.Photo, model.state.value.kind)
        assertTrue(
            model.state.value.roll.current
                ?.sentCaption
                .orEmpty()
                .endsWith("/games/pixel-run"),
        )
    }

    @Test
    fun `a refused story waits for the person`() = test {
        val shelf = shelf()
        val stories = FakeStories(answers = mutableListOf(StoryPublishResult.Failed(StoryProblem.RoomGone)))
        val model = opened(stories, draft = StoryDraft(gameId = "pixel-run"), shelf = shelf)
        model.onIntent(StoryIntent.Write("Come"))
        model.onIntent(StoryIntent.Share(painter))
        advanceTimeBy(100)
        val entry = shelf.entries.value.single()
        assertIs<Status.Failed>(entry.status)
        reopened.put(entry.id)
        val again = opened(stories, shelf = shelf)
        assertEquals("Come", again.state.value.words)
        assertEquals(StoryProblem.RoomGone, again.state.value.problem)
        assertNull(again.state.value.game)
    }

    @Test
    fun `without a connection the story stays in line`() = test {
        val shelf = shelf()
        val stories =
            FakeStories(
                answers =
                    mutableListOf(
                        StoryPublishResult.Failed(StoryProblem.Offline),
                        StoryPublishResult.Published(persistentListOf("9")),
                    ),
            )
        val model = opened(stories, shelf = shelf)
        model.onIntent(StoryIntent.ChooseKind(SavedStory.Kind.Text))
        model.onIntent(StoryIntent.Write("Later"))
        model.onIntent(StoryIntent.Share(painter))
        advanceTimeBy(100)
        assertEquals(1, shelf.entries.value.size)
        val outbox = StoryOutbox(shelf, stories, FakeSession(), backgroundScope, {})
        assertTrue(outbox.drain())
        assertEquals(0, shelf.entries.value.size)
        assertEquals(2, stories.parcels.size)
    }

    @Test
    fun `words that are too long can not go out`() = test {
        val model = opened()
        model.onIntent(StoryIntent.ChooseKind(SavedStory.Kind.Text))
        assertEquals(false, model.state.value.canShare)
        model.onIntent(StoryIntent.Write("a".repeat(301)))
        assertEquals(-1, model.state.value.left)
        assertEquals(false, model.state.value.canShare)
        model.onIntent(StoryIntent.Write("a"))
        assertTrue(model.state.value.canShare)
    }

    @Test
    fun `a draft comes back with its stickers`() = test {
        val model = opened(shelf = shelf())
        model.onIntent(StoryIntent.ChooseKind(SavedStory.Kind.Text))
        model.onIntent(StoryIntent.PutSticker(Sticker("s", Sticker.Kind.Mention, "mia")))
        model.onIntent(StoryIntent.Leave)
        assertTrue(model.state.value.asksAboutLeaving)
        model.onIntent(StoryIntent.SaveAndLeave)
        runCurrent()
        val next = opened(shelf = shelf())
        assertEquals(
            "s",
            next.state.value.textDecor.stickers
                .single()
                .id,
        )
        assertTrue(next.state.value.isRestored)
    }
}
