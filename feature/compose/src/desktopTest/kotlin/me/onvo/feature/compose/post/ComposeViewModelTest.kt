package me.onvo.feature.compose.post

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.posts.PostAudience
import me.onvo.feature.compose.FakeGames
import me.onvo.feature.compose.FakeGifs
import me.onvo.feature.compose.FakePosts
import me.onvo.feature.compose.FakeSession
import me.onvo.feature.compose.FakeUploads
import me.onvo.feature.compose.Mia
import me.onvo.feature.compose.game
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.newFolder
import me.onvo.feature.compose.outbox.PostOutbox
import me.onvo.feature.compose.post
import me.onvo.feature.compose.postShelf
import me.onvo.feature.compose.refusal
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.Handover

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeViewModelTest {
    private val posts = FakePosts(mutableListOf(AppResult.success(post("Hello", Instant.fromEpochMilliseconds(0)))))
    private val games = FakeGames(game())
    private val reopened = Handover<String>()
    private val folder = newFolder()
    private val handle = SavedStateHandle()
    private var time = 0L
    private val address = "https://onvo.me/games/pixel-run"

    @AfterTest
    fun after() = Dispatchers.resetMain()

    private fun test(run: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        run()
    }

    private fun TestScope.shelf() = postShelf(StandardTestDispatcher(testScheduler), folder) { time++ }

    private fun TestScope.model(
        shelf: Shelf<SavedPost>,
        saved: SavedStateHandle = SavedStateHandle(),
        session: FakeSession = FakeSession(),
    ) = ComposeViewModel(
        shelf,
        PostOutbox(shelf, posts, FakeUploads(), session, backgroundScope, {}),
        posts,
        games,
        FakeGifs(),
        session,
        reopened,
        backgroundScope,
        saved,
    )

    private fun TestScope.opened(
        draft: ComposeDraft = ComposeDraft(),
        shelf: Shelf<SavedPost> = shelf(),
        saved: SavedStateHandle = SavedStateHandle(),
    ) = model(shelf, saved).also {
        it.onIntent(ComposeIntent.Open(draft))
        runCurrent()
    }

    @Test
    fun `nothing to post at first`() = test {
        val model = opened()
        assertEquals(false, model.state.value.canPost)
        model.onIntent(ComposeIntent.Write("  "))
        assertEquals(false, model.state.value.canPost)
        model.onIntent(ComposeIntent.Write("Hi"))
        assertTrue(model.state.value.canPost)
        model.onIntent(ComposeIntent.Write("a".repeat(1001)))
        assertEquals(false, model.state.value.canPost)
    }

    @Test
    fun `a pasted address becomes a card and gets its name`() = test {
        games.isKnown = false
        val model = opened()
        model.onIntent(ComposeIntent.Write("Try this $address"))
        assertEquals("Try this", model.state.value.text)
        runCurrent()
        val card = assertIs<Attachment.Game>(model.state.value.attachment)
        assertEquals("Pixel Run", card.ref.title)
    }

    @Test
    fun `an address without a game goes back into the text`() = test {
        val model = opened()
        model.onIntent(ComposeIntent.Write("See https://onvo.me/games/nothing-here"))
        assertIs<Attachment.Game>(model.state.value.attachment)
        runCurrent()
        assertEquals(Attachment.None, model.state.value.attachment)
        assertEquals(
            "See https://onvo.me/games/nothing-here",
            model.state.value.text
                .trim(),
        )
        // It is not tried again with the next letter.
        model.onIntent(ComposeIntent.Write(model.state.value.text + " "))
        assertEquals(Attachment.None, model.state.value.attachment)
    }

    @Test
    fun `a picture is not replaced by an address`() = test {
        val model = opened()
        model.onIntent(ComposeIntent.AttachPicture(byteArrayOf(1), SavedCard.Picture.Look.Photo, 40, 30))
        assertEquals(Attachment.Loading, model.state.value.attachment)
        runCurrent()
        model.onIntent(ComposeIntent.Write("Try $address"))
        assertIs<Attachment.Picture>(model.state.value.attachment)
        assertEquals("Try $address", model.state.value.text)
    }

    @Test
    fun `leaving asks only when something would be lost`() = test {
        val model = opened(ComposeDraft(gameId = "pixel-run"))
        model.effects.test {
            // The card came along and was never touched.
            model.onIntent(ComposeIntent.Leave)
            assertEquals(ComposeEffect.Close, awaitItem())
        }
        val other = opened()
        other.onIntent(ComposeIntent.Write("Words"))
        other.onIntent(ComposeIntent.Leave)
        assertTrue(other.state.value.asksAboutLeaving)
        other.onIntent(ComposeIntent.KeepWriting)
        assertEquals(false, other.state.value.asksAboutLeaving)
    }

    @Test
    fun `a draft is written while somebody types and comes back`() = test {
        val shelf = shelf()
        val model = opened(shelf = shelf)
        model.onIntent(ComposeIntent.Write("Words"))
        model.onIntent(ComposeIntent.ChooseAudience(PostAudience.Followers))
        assertEquals(0, shelf.entries.value.size)
        advanceTimeBy(600)
        assertEquals(
            "Words",
            shelf.entries.value
                .single()
                .content.text,
        )

        val next = opened(shelf = shelf())
        assertEquals("Words", next.state.value.text)
        assertEquals(PostAudience.Followers, next.state.value.audience)
        assertTrue(next.state.value.isRestored)
        // It is on the phone already, so there is nothing to ask about.
        next.onIntent(ComposeIntent.Leave)
        assertEquals(false, next.state.value.asksAboutLeaving)
    }

    @Test
    fun `an emptied text is no draft`() = test {
        val shelf = shelf()
        val model = opened(shelf = shelf)
        model.onIntent(ComposeIntent.Write("Words"))
        advanceTimeBy(600)
        model.onIntent(ComposeIntent.Write(""))
        advanceTimeBy(600)
        assertEquals(0, shelf.entries.value.size)
        model.onIntent(ComposeIntent.Write("Again"))
        advanceTimeBy(600)
        assertEquals(
            "Again",
            shelf.entries.value
                .single()
                .content.text,
        )
    }

    @Test
    fun `sharing something new leaves the last draft alone`() = test {
        val shelf = shelf()
        shelf.open("1")
        shelf.put(Saved("old", "1", content = SavedPost("Old words")))
        val model = opened(ComposeDraft(text = "Shared"), shelf)
        assertEquals("Shared", model.state.value.text)
        assertEquals(
            listOf("old"),
            model.state.value.drafts
                .map { it.id },
        )
        model.onIntent(ComposeIntent.OpenDraft("old"))
        advanceTimeBy(600)
        assertEquals("Old words", model.state.value.text)
        assertEquals(
            setOf("old"),
            shelf.entries.value
                .map { it.id }
                .toSet(),
        )
    }

    @Test
    fun `it goes on after the system ended the app`() = test {
        val first = opened(ComposeDraft(text = "Shared"), saved = handle)
        first.onIntent(ComposeIntent.Write("Shared and more"))
        first.onIntent(ComposeIntent.Pause)
        runCurrent()
        val second = opened(ComposeDraft(text = "Shared"), saved = handle)
        assertEquals("Shared and more", second.state.value.text)
    }

    @Test
    fun `posting closes at once and sends afterwards`() = test {
        val shelf = shelf()
        val model = opened(shelf = shelf)
        model.onIntent(ComposeIntent.Write("Hello"))
        model.effects.test {
            model.onIntent(ComposeIntent.Post)
            assertEquals(ComposeEffect.Sent, awaitItem())
        }
        // A second tap does nothing.
        model.onIntent(ComposeIntent.Post)
        advanceTimeBy(1_000)
        assertEquals(listOf<String?>("Hello"), posts.drafts.map { it.body })
        assertEquals(0, shelf.entries.value.size)
    }

    @Test
    fun `an address at the end goes out as a card`() = test {
        val model = opened()
        address.fold("") { typed, letter -> (typed + letter).also { model.onIntent(ComposeIntent.Write(it)) } }
        assertEquals(Attachment.None, model.state.value.attachment)
        model.onIntent(ComposeIntent.Post)
        advanceTimeBy(1_000)
        assertNull(posts.drafts.single().body)
        assertNotNull(posts.drafts.single().attachment)
    }

    @Test
    fun `a post that did not go out can be changed`() = test {
        val shelf = shelf()
        shelf.open("1")
        shelf.put(Saved("a", "1", status = Status.Failed(PublishProblem.TooFast.name), content = SavedPost("Hello")))
        reopened.put("a")
        val model = opened(shelf = shelf)
        assertEquals("Hello", model.state.value.text)
        assertEquals(PublishProblem.TooFast, model.state.value.problem)
        assertEquals(Status.Draft, shelf["a"]?.status)
    }

    @Test
    fun `a quote needs words and a post that is still there`() = test {
        posts.loaded = AppResult.success(post("Original", Instant.fromEpochMilliseconds(0)))
        val model = opened(ComposeDraft(quotePostId = "p"))
        assertEquals(
            "Original",
            model.state.value.quote
                ?.body,
        )
        assertEquals(false, model.state.value.canPost)
        model.onIntent(ComposeIntent.Write("So true"))
        assertTrue(model.state.value.canPost)

        posts.loaded = AppResult.failure(refusal(404))
        val gone = opened(ComposeDraft(quotePostId = "other"))
        gone.onIntent(ComposeIntent.Write("So true"))
        assertTrue(
            gone.state.value.quote
                ?.isGone == true,
        )
        assertEquals(false, gone.state.value.canPost)
    }

    @Test
    fun `a room comes as a room`() = test {
        val model = opened(ComposeDraft(gameId = "pixel-run", room = me.onvo.navigation.ShareRoom("r1", "Mia's room")))
        val card = assertIs<Attachment.Game>(model.state.value.attachment)
        assertEquals(GameShareKind.Room, card.ref.kind)
        assertEquals("r1", card.ref.room)
        assertTrue(model.state.value.canPost)
    }

    @Test
    fun `a private account is told who will see it`() = test {
        val model = model(shelf(), session = FakeSession(Mia.copy(isPrivate = true)))
        model.onIntent(ComposeIntent.Open(ComposeDraft()))
        runCurrent()
        assertTrue(model.state.value.isNarrowed)
        model.onIntent(ComposeIntent.ChooseAudience(PostAudience.Private))
        assertEquals(false, model.state.value.isNarrowed)
    }
}
