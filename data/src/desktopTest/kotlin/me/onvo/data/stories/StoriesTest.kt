package me.onvo.data.stories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.media.UploadsRepositoryImpl
import me.onvo.data.social.Answer
import me.onvo.data.social.FakeServer
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.stories.StoriesRepository.Reason
import me.onvo.domain.stories.Story
import me.onvo.platform.picture.pictureEncoder

private const val TRAY = "GET /stories"
private val start = Instant.parse("2026-12-25T00:00:00Z")

class StoriesTest {
    private class Parts(
        test: TestScope,
    ) {
        val server = FakeServer(test)
        private val uploads = UploadsRepositoryImpl(server.api, server.http, server.app, pictureEncoder())
        val stories =
            StoriesRepositoryImpl(
                server.api,
                server.app,
                uploads,
                guestAvatar = { "https://example.org/guest.png" },
                now = { start + test.currentTime.milliseconds },
                clock = test.testTimeSource,
            )

        val row: List<String> get() =
            stories.tray.value.stories
                .map { it.id }

        fun story(id: String): Story = checkNotNull(stories.peek(id))
    }

    @Test
    fun readsRecordedStories() = runTest {
        val parts = Parts(this)
        parts.server.fixture(TRAY, "stories/list").fixture("GET /stories/7", "stories/one-game-game")
        parts.server.fixture("GET /stories/1/viewers", "stories/viewers").fixture("GET /stories/viewers", "stories/viewers")
        parts.server.fixture("GET /stories/1/comments", "stories/comments-rich")
        parts.stories.refresh(Reason.Appeared)
        val tray = parts.stories.tray.value
        assertTrue(tray.isLoaded)
        assertEquals(8, tray.stories.size)
        assertEquals(22, parts.story("6").likes)
        assertEquals(
            "200",
            parts.server.seen
                .first()
                .query["limit"],
        )

        assertEquals(
            50,
            parts.stories
                .viewers("1")
                .getOrNull()
                ?.size,
        )
        val comments = checkNotNull(parts.stories.comments("1").getOrNull())
        assertEquals("12", comments[0].replies.single().id)
        assertTrue(comments[1].author.isGuest)
    }

    @Test
    fun aStoryWithoutAPictureHasNone() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1, image = "https://example.org/guest.png"), storyJson(2)))
        parts.stories.refresh(Reason.Appeared)
        assertNull(parts.story("1").imageUrl)
        assertNotNull(parts.story("2").imageUrl)
    }

    @Test
    fun asksAgainOnlyWhenItIsTimeOrSomethingChanged() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1)))
        parts.stories.refresh(Reason.Appeared)
        parts.stories.refresh(Reason.Appeared)
        assertEquals(1, parts.server.count(TRAY))
        parts.stories.refresh(Reason.Changed)
        assertEquals(2, parts.server.count(TRAY))
        delay(1.minutes + 1.milliseconds)
        parts.stories.refresh(Reason.Appeared)
        assertEquals(3, parts.server.count(TRAY))
    }

    @Test
    fun aChangeIsNotServedByAnOlderRequest() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on(TRAY) {
            gate.await()
            Answer(storiesJson(storyJson(1)))
        }
        parts.server.on(TRAY, storiesJson(storyJson(2), storyJson(1)))
        val first = async { parts.stories.refresh(Reason.Appeared) }
        runCurrent()
        // Two changes at once need one new answer between them.
        val changes = List(2) { launch { parts.stories.refresh(Reason.Changed) } }
        runCurrent()
        gate.complete(Unit)
        first.await()
        changes.forEach { it.join() }
        assertEquals(listOf("2", "1"), parts.row)
        assertEquals(2, parts.server.count(TRAY))
    }

    @Test
    fun theRowStaysStillWhileSomebodyWatches() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1))).on(TRAY, storiesJson(storyJson(2)))
        parts.stories.refresh(Reason.Appeared)
        parts.stories.startWatching("a")
        parts.stories.refresh(Reason.Changed)
        assertEquals(listOf("1"), parts.row)
        parts.stories.startWatching("b")
        parts.stories.stopWatching("a")
        runCurrent()
        assertEquals(1, parts.server.count(TRAY))
        parts.stories.stopWatching("b")
        runCurrent()
        assertEquals(listOf("2"), parts.row)
    }

    @Test
    fun anAnswerOfTheLastAccountShowsNothing() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on(TRAY) {
            gate.await()
            Answer(storiesJson(storyJson(1)))
        }
        val asked = launch { parts.stories.refresh(Reason.Appeared) }
        runCurrent()
        SessionGeneration.advance()
        parts.stories.clearSession()
        gate.complete(Unit)
        asked.join()
        assertTrue(parts.row.isEmpty())
        assertFalse(parts.stories.tray.value.isLoaded)
    }

    @Test
    fun aStoryLeavesTheRowWhenItEnds() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1, expiresAt = "2026-12-25T00:00:30.000Z"), storyJson(2)))
        parts.stories.refresh(Reason.Appeared)
        assertEquals(listOf("1", "2"), parts.row)
        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(listOf("2"), parts.row)
    }

    @Test
    fun keepsWhatItHasWithoutANetwork() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1))).offline(TRAY)
        parts.stories.refresh(Reason.Appeared)
        parts.stories.refresh(Reason.Changed)
        assertEquals(listOf("1"), parts.row)
        assertNotNull(parts.stories.tray.value.error)
        assertFalse(parts.stories.tray.value.isLoading)
    }

    // Opening

    @Test
    fun playsAPersonFromTheFirstUnseenStory() = runTest {
        val parts = Parts(this)
        parts.server.on(
            TRAY,
            storiesJson(
                storyJson(3, createdAt = "2026-12-24T12:00:00.000Z"),
                storyJson(2, createdAt = "2026-12-24T11:00:00.000Z"),
                storyJson(1, createdAt = "2026-12-24T10:00:00.000Z", seen = true),
            ),
        )
        parts.stories.refresh(Reason.Appeared)
        val opening = checkNotNull(parts.stories.open("3", order = emptyList()).getOrNull())
        assertEquals(listOf("1", "2", "3"), opening.order.toList())
        assertEquals("2", opening.story.id)
        assertEquals(1, parts.server.seen.size)
    }

    @Test
    fun opensALinkedStoryWithTheOthersOfItsAuthor() = runTest {
        val parts = Parts(this)
        parts.server.on("GET /stories/5", """{"data":${storyJson(5).dropLast(1)},"series":[${storyJson(4)},${storyJson(5)}]}}""")
        val opening = checkNotNull(parts.stories.open("5").getOrNull())
        assertEquals("5", opening.story.id)
        assertEquals(listOf("4", "5"), opening.order.toList())
        assertEquals(
            "1",
            parts.server.seen
                .single()
                .query["series"],
        )
        // It plays, and yet it does not belong into the row.
        assertTrue(parts.row.isEmpty())
        assertNotNull(parts.stories.peek("4"))
    }

    @Test
    fun aSlowServerDoesNotHoldBackAKnownStory() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1), next = "more"))
        parts.server.on("GET /stories/1") {
            delay(20_000)
            Answer("{}")
        }
        parts.stories.refresh(Reason.Appeared)
        val before = currentTime
        assertEquals(
            "1",
            parts.stories
                .open("1")
                .getOrNull()
                ?.story
                ?.id,
        )
        assertEquals(3_000, currentTime - before)
    }

    @Test
    fun aDeletedStorySaysSoAndLeavesTheRow() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1), next = "more")).on("GET /stories/1", FakeServer.error("not_found"), 404)
        parts.stories.refresh(Reason.Appeared)
        assertIs<AppResult.Failure<AppError>>(parts.stories.open("1"))
        assertTrue(parts.row.isEmpty())
    }

    // Views and likes

    @Test
    fun tellsEachViewOnceAndNotFasterThanAllowed() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(*Array(12) { storyJson(it + 1) })).on("POST /stories/views", FakeServer.EMPTY)
        parts.stories.refresh(Reason.Appeared)
        repeat(12) { parts.stories.saw("${it + 1}") }
        parts.stories.saw("1")
        parts.stories.saw("2", tells = false)
        runCurrent()
        // The row took one of the eight places.
        assertEquals(7, parts.server.count("POST /stories/views"))
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(12, parts.server.count("POST /stories/views"))
        assertTrue(
            parts.stories.tray.value.stories
                .all { it.seen },
        )
    }

    @Test
    fun aViewWaitsForTheNetwork() = runTest {
        val parts = Parts(this)
        parts.server
            .on(TRAY, storiesJson(storyJson(1)))
            .offline("POST /stories/views")
            .on("POST /stories/views", FakeServer.EMPTY)
        parts.stories.refresh(Reason.Appeared)
        parts.stories.saw("1")
        runCurrent()
        assertEquals(1, parts.server.count("POST /stories/views"))
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(2, parts.server.count("POST /stories/views"))
    }

    @Test
    fun aLikeShowsAtOnceAndComesBackWhenRefused() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1, likes = 3))).on("POST /stories/1/likes", FakeServer.error("internal_error"), 500)
        parts.stories.refresh(Reason.Appeared)
        parts.stories.setLiked("1", true)
        assertEquals(4, parts.story("1").likes)
        advanceTimeBy(400)
        runCurrent()
        assertEquals(3, parts.story("1").likes)
        assertFalse(parts.story("1").liked)
    }

    @Test
    fun manyTapsBecomeOneRequest() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1))).on("POST /stories/1/likes", FakeServer.EMPTY)
        parts.stories.refresh(Reason.Appeared)
        listOf(true, false, true, false, true).forEach { parts.stories.setLiked("1", it) }
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, parts.server.count("POST /stories/1/likes"))
        assertEquals(0, parts.server.count("DELETE /stories/1/likes"))
        assertTrue(parts.story("1").liked)
    }

    // Own stories

    @Test
    fun aRefusedDeletionPutsTheStoryBackInItsPlace() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(3), storyJson(2), storyJson(1)))
        parts.server
            .on(
                "DELETE /stories",
                FakeServer.error("internal_error"),
                500,
            ).on("DELETE /stories", FakeServer.error("not_found"), 404)
        parts.stories.refresh(Reason.Appeared)
        assertIs<AppResult.Failure<AppError>>(parts.stories.delete("2"))
        assertEquals(listOf("3", "2", "1"), parts.row)
        // It had ended by itself.
        assertIs<AppResult.Success<Unit>>(parts.stories.delete("2"))
        assertEquals(listOf("3", "1"), parts.row)
    }

    @Test
    fun aRefusedCaptionReturns() = runTest {
        val parts = Parts(this)
        parts.server.on(TRAY, storiesJson(storyJson(1))).on("PATCH /stories/1", FakeServer.error("internal_error"), 500)
        parts.stories.refresh(Reason.Appeared)
        parts.stories.setCaption("1", "New")
        assertEquals("Story 1", parts.story("1").caption)
    }
}

internal fun storiesJson(
    vararg stories: String,
    next: String? = null,
) = """{"data":[${stories.joinToString()}],"meta":{"has_more":${next != null},"cursor":${next?.let { "\"$it\"" }}}}"""

internal fun storyJson(
    id: Int,
    user: Int = 7,
    seen: Boolean = false,
    likes: Int = 0,
    image: String = "https://example.org/$id.webp",
    createdAt: String = "2026-12-24T20:00:00.000Z",
    expiresAt: String = "2026-12-31T00:00:00.000Z",
) = """{"id":"$id","user_id":"$user","username":"person$user","image_url":"$image","media":null,"caption":"Story $id",
    "likes_count":$likes,"viewers_count":0,"liked":false,"seen":$seen,"expires_at":"$expiresAt","created_at":"$createdAt"}"""
