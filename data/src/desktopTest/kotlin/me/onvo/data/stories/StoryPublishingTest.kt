package me.onvo.data.stories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.social.FakeServer
import me.onvo.domain.games.GameShare
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.Upload
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.stories.StoryFrame
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryPublishing

class StoryPublishingTest {
    /** Names each file after its content. */
    private class FakeUploads : UploadsRepository {
        val asked = mutableListOf<String>()
        var failing = setOf<String>()
        var error: AppError = AppError.Network.ServerError(500)
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun upload(
            picture: ByteArray,
            kind: UploadKind,
            onProgress: (Float) -> Unit,
        ): AppResult<UploadedFile, AppError> {
            val name = picture.decodeToString()
            asked += name
            onProgress(1f)
            gate?.await()
            return if (name in failing) AppResult.failure(error) else AppResult.success(UploadedFile("file-$name", "u", "image/jpeg"))
        }

        override fun start(
            picture: ByteArray,
            kind: UploadKind,
        ): Upload = object : Upload {
            override val state: StateFlow<Nothing> get() = error("unused")

            override suspend fun await() = awaitCancellation()

            override fun retry() = Unit

            override fun cancel() = Unit
        }
    }

    private class Parts(
        test: TestScope,
    ) {
        val server = FakeServer(test)
        val uploads = FakeUploads()
        val stories =
            StoriesRepositoryImpl(server.api, server.app, uploads, now = {
                Instant.parse("2026-12-24T20:00:00Z") + test.currentTime.milliseconds
            })

        suspend fun problem(parcel: StoryParcel): StoryProblem = assertIs<StoryPublishResult.Failed>(stories.publish(parcel, "7")).problem
    }

    private fun pictures(
        vararg names: String,
        replaces: String? = null,
    ) = StoryParcel(
        StoryParcel.Content.Pictures(names.map { StoryFrame(it, "Caption $it") { it.encodeToByteArray() } }.toImmutableList()),
        replaces = replaces,
    )

    private fun game(kind: GameShareKind) =
        StoryParcel(StoryParcel.Content.Game(GameShare("mosslight", kind, room = "r1".takeIf { kind == GameShareKind.Room }), null))

    @Test
    fun publishesSeveralPicturesInOneRequest() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /stories/batch", """{"data":{"ids":["8","9"]}}""").on("GET /stories", storiesJson(storyJson(8), storyJson(9)))
        val result = parts.stories.publish(pictures("a", "b"), "7")
        assertEquals(StoryPublishResult.Published(persistentListOf("8", "9")), result)
        val photos =
            checkNotNull(
                parts.server.seen
                    .first()
                    .body,
            ).jsonObject
                .getValue("photos")
                .jsonArray
                .map { it.jsonObject }
        assertEquals(listOf("file-a", "file-b"), photos.map { it.getValue("upload_id").jsonPrimitive.content })
        assertEquals(StoryPublishing.Idle, parts.stories.publishing.value)
        assertEquals(2, parts.stories.tray.value.stories.size)
    }

    @Test
    fun aSecondAttemptUploadsOnlyWhatIsMissing() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /stories/batch", """{"data":{"ids":["8","9","10"]}}""").on("GET /stories", storiesJson())
        parts.uploads.failing = setOf("b")
        val parcel = pictures("a", "b", "c")
        assertEquals(StoryProblem.PhotoFailed(1), parts.problem(parcel))
        assertTrue(parts.server.seen.isEmpty())
        parts.uploads.failing = emptySet()
        assertIs<StoryPublishResult.Published>(parts.stories.publish(parcel, "7"))
        assertEquals(1, parts.uploads.asked.count { it == "a" })
        assertEquals(2, parts.uploads.asked.count { it == "b" })
    }

    @Test
    fun aFailedUploadDoesNotCostTheCurrentStory() = runTest {
        val parts = Parts(this)
        parts.uploads.failing = setOf("a")
        parts.uploads.error = AppError.Network.NoConnection()
        assertEquals(StoryProblem.Offline, parts.problem(pictures("a", replaces = "3")))
        assertEquals(0, parts.server.count("DELETE /stories"))
    }

    @Test
    fun looksForAStoryWhoseAnswerGotLost() = runTest {
        val parts = Parts(this)
        parts.server
            .offline(
                "POST /stories",
            ).on("GET /stories", storiesJson())
            .on("GET /stories", storiesJson(storyJson(8), storyJson(5, user = 2)))
        assertEquals(StoryPublishResult.Published(persistentListOf("8")), parts.stories.publish(pictures("a"), "7"))
        assertEquals(1, parts.server.count("POST /stories"))
    }

    @Test
    fun saysWhatIsWrong() = runTest {
        suspend fun refused(
            parcel: StoryParcel,
            status: Int,
            body: String,
        ): StoryProblem {
            val parts = Parts(this)
            parts.server.on("POST /stories", body, status).on("GET /stories", storiesJson())
            return parts.problem(parcel)
        }

        val limit = FakeServer.error("rate_limited", "One story per day limit reached", """{"reason":"story_limit","remaining":0}""")
        assertEquals(StoryProblem.Limit, refused(pictures("a"), 429, limit))
        assertEquals(StoryProblem.TooMany(2), refused(pictures("a"), 429, limit.replace("\"remaining\":0", "\"remaining\":2")))
        assertEquals(StoryProblem.TooFast, refused(pictures("a"), 429, FakeServer.error("rate_limited")))
        assertEquals(StoryProblem.UploadFailed, refused(pictures("a"), 422, FakeServer.error("validation_error")))
        assertEquals(StoryProblem.RoomGone, refused(game(GameShareKind.Room), 404, FakeServer.error("not_found", "Room not found")))
        assertEquals(StoryProblem.GameGone, refused(game(GameShareKind.Room), 404, FakeServer.error("not_found", "Game not found")))
        assertEquals(StoryProblem.RoomClosed, refused(game(GameShareKind.Room), 409, FakeServer.error("conflict")))
        assertEquals(StoryProblem.SoloOnly, refused(game(GameShareKind.Invite), 422, FakeServer.error("validation_error")))
    }

    @Test
    fun aStoryThatIsUploadingStaysWithItsAccount() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.uploads.gate = gate
        val publishing = async { runCatching { parts.stories.publish(pictures("a"), "7") } }
        runCurrent()
        assertIs<StoryPublishing.Uploading>(parts.stories.publishing.value)
        assertEquals(StoryPublishResult.Busy, parts.stories.publish(pictures("b"), "7"))
        SessionGeneration.advance()
        parts.stories.clearSession()
        gate.complete(Unit)
        advanceTimeBy(60_000)
        assertTrue(publishing.await().isFailure)
        assertTrue(parts.server.seen.isEmpty())
        assertEquals(StoryPublishing.Idle, parts.stories.publishing.value)
    }
}
