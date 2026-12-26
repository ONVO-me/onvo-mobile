package me.onvo.feature.compose.outbox

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.PostAttachment
import me.onvo.feature.compose.FakePosts
import me.onvo.feature.compose.FakeSession
import me.onvo.feature.compose.FakeUploads
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.logic.SavedGame
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.logic.SavedQuote
import me.onvo.feature.compose.post
import me.onvo.feature.compose.postShelf
import me.onvo.feature.compose.refusal
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status

class PostOutboxTest {
    private val start = Instant.fromEpochMilliseconds(1_800_000_000_000)
    private val posts = FakePosts()
    private val uploads = FakeUploads()
    private var wakes = 0

    private class Setting(
        val shelf: Shelf<SavedPost>,
        val outbox: PostOutbox,
    )

    private suspend fun TestScope.setting(vararg entries: SavedPost): Setting {
        val shelf = postShelf(StandardTestDispatcher(testScheduler)) { currentTime }
        shelf.open("1")
        entries.forEachIndexed { index, post -> shelf.put(Saved("$index", "1", status = Status.Queued, content = post)) }
        val outbox = PostOutbox(shelf, posts, uploads, FakeSession(), backgroundScope, { wakes++ }) { start + currentTime.milliseconds }
        return Setting(shelf, outbox)
    }

    private val sent = AppResult.success(post("Hello", start))

    @Test
    fun `a post goes out and leaves nothing behind`() = runTest {
        posts.answers += sent
        val now = setting(SavedPost(" Hello ", topicSlug = Category.Food.slug))
        assertTrue(now.outbox.drain())
        assertEquals("Hello", posts.drafts.single().body)
        assertEquals(Category.Food, posts.drafts.single().category)
        assertEquals(0, now.shelf.entries.value.size)
        assertNull(now.outbox.current.value)
    }

    @Test
    fun `sending asks the system for help first`() = runTest {
        posts.answers += sent
        val now = setting()
        now.outbox.send(Saved("a", "1", content = SavedPost("Hello")))
        assertEquals(1, wakes)
    }

    @Test
    fun `a refused post is not searched for`() = runTest {
        posts.answers += AppResult.failure(refusal(409))
        val now = setting(SavedPost("Hello", card = SavedCard.Game(SavedGame(GameRef("g", GameShareKind.Room, room = "r")))))
        assertTrue(now.outbox.drain())
        assertEquals(listOf("send"), posts.calls)
        assertEquals(PublishProblem.RoomGone, now.shelf["0"]?.problem)
    }

    @Test
    fun `a lost answer finds the post`() = runTest {
        posts.answers += AppResult.failure(refusal(502))
        posts.own = { AppResult.success(Page(listOf(post("Hello", start)))) }
        val now = setting(SavedPost("Hello"))
        assertTrue(now.outbox.drain())
        assertEquals(listOf("send", "find"), posts.calls)
        assertEquals(1, posts.announced.size)
        assertEquals(0, now.shelf.entries.value.size)
    }

    @Test
    fun `a post that never arrived is sent once more`() = runTest {
        posts.answers = mutableListOf(AppResult.failure(refusal(0)), sent)
        val now = setting(SavedPost("Hello"))
        assertTrue(now.outbox.drain())
        assertEquals(listOf("send", "find", "find", "find", "send"), posts.calls)
        assertTrue(currentTime >= 20_000, "It has to wait until the lists are surely up to date")
        assertEquals(0, now.shelf.entries.value.size)
    }

    @Test
    fun `it is never sent a third time`() = runTest {
        posts.answers += AppResult.failure(refusal(0))
        val now = setting(SavedPost("Hello"))
        now.outbox.drain()
        assertEquals(2, posts.calls.count { it == "send" })
        assertEquals(PublishProblem.Other, now.shelf["0"]?.problem)
    }

    @Test
    fun `without an answer about the past nothing is sent`() = runTest {
        posts.answers += AppResult.failure(refusal(0))
        posts.own = { AppResult.failure(AppError.Network.NoConnection()) }
        val now = setting(SavedPost("Hello"))
        assertEquals(false, now.outbox.drain())
        assertIs<Status.Sending>(now.shelf["0"]?.status)
        // The app was closed meanwhile. The post is there, so it must not be sent again.
        posts.own = { AppResult.success(Page(listOf(post("Hello", start)))) }
        assertTrue(now.outbox.drain())
        assertEquals(1, posts.calls.count { it == "send" })
    }

    @Test
    fun `rows of the last visit prove nothing`() = runTest {
        posts.answers += AppResult.failure(refusal(0))
        posts.own = { AppResult.success(Page(emptyList(), savedBecause = AppError.Network.NoConnection())) }
        val now = setting(SavedPost("Hello"))
        assertEquals(false, now.outbox.drain())
        assertEquals(1, posts.calls.count { it == "send" })
    }

    @Test
    fun `a picture that went up is not sent twice`() = runTest {
        posts.answers = mutableListOf(AppResult.failure(refusal(400)), sent)
        val now = setting()
        val file = assertNotNull(now.shelf.addFile(byteArrayOf(1), "jpg"))
        now.shelf.put(
            Saved("a", "1", status = Status.Queued, content = SavedPost(card = SavedCard.Picture(file, SavedCard.Picture.Look.Drawing))),
        )
        now.outbox.drain()
        assertEquals(PublishProblem.Other, now.shelf["a"]?.problem)
        now.shelf.update("a") { it.copy(status = Status.Queued) }
        now.outbox.drain()
        assertEquals(listOf(UploadKind.MessageMedia), uploads.kinds)
        val photo = posts.drafts.last().attachment as PostAttachment.Photo
        assertEquals("u1", photo.file.id)
        assertTrue(photo.isDrawing)
        assertNull(now.shelf.read(file))
    }

    @Test
    fun `a file the server forgot goes up again`() = runTest {
        posts.answers = mutableListOf(AppResult.failure(refusal(400, "invalid_upload")), sent)
        uploads.answers = mutableListOf("u1", "u2").mapTo(mutableListOf()) { AppResult.success(UploadedFile(it, "", "image/jpeg")) }
        val now = setting()
        val file = assertNotNull(now.shelf.addFile(byteArrayOf(1), "jpg"))
        now.shelf.put(Saved("a", "1", status = Status.Queued, content = SavedPost(card = SavedCard.Picture(file))))
        now.outbox.drain()
        assertEquals("u2", (posts.drafts.last().attachment as PostAttachment.Photo).file.id)
        assertEquals(0, now.shelf.entries.value.size)
    }

    @Test
    fun `without a connection it stays in line`() = runTest {
        uploads.answers = mutableListOf(AppResult.failure(AppError.Network.NoConnection()))
        val now = setting()
        val file = assertNotNull(now.shelf.addFile(byteArrayOf(1), "jpg"))
        now.shelf.put(Saved("a", "1", status = Status.Queued, content = SavedPost(card = SavedCard.Picture(file))))
        assertEquals(false, now.outbox.drain())
        assertEquals(Status.Queued, now.shelf["a"]?.status)
    }

    @Test
    fun `a busy server gets a rest`() = runTest {
        posts.answers = mutableListOf(AppResult.failure(refusal(429)), sent)
        val now = setting(SavedPost("Hello"))
        assertTrue(now.outbox.drain())
        assertEquals(listOf("send", "send"), posts.calls)
        assertTrue(currentTime >= 1_000)
    }

    @Test
    fun `a quote uses its own way`() = runTest {
        posts.answers += sent
        val now = setting(SavedPost("Look", quote = SavedQuote("77", "7")))
        now.outbox.drain()
        assertEquals(listOf("77" to "Look"), posts.quotes)
    }

    @Test
    fun `the oldest goes first`() = runTest {
        posts.answers += sent
        val now = setting(SavedPost("One"))
        testScheduler.advanceTimeBy(5)
        now.shelf.put(Saved("b", "1", status = Status.Queued, content = SavedPost("Two")))
        now.outbox.drain()
        assertEquals(listOf<String?>("One", "Two"), posts.drafts.map { it.body })
    }
}
