package me.onvo.data.stories

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.body
import me.onvo.data.session.ensureSameAccount
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryClip
import me.onvo.domain.stories.StoryClipUploadResult
import me.onvo.domain.stories.StoryFrame
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.VideoShare

/** Publishes own stories, one parcel at a time. */
internal class StoryPublisher(
    private val api: Api,
    private val uploads: UploadsRepository,
    private val requests: StoryRequests,
    private val tray: Tray,
    private val now: () -> Instant = { Clock.System.now() },
) {
    /** What the publisher needs from the stories of this login. */
    interface Tray {
        fun isOver(id: String): Boolean

        fun own(me: String?): List<String>

        suspend fun delete(id: String): AppResult<Unit, AppError>

        /** Asks the server now. */
        suspend fun fetch(): List<Story>?

        suspend fun refresh()
    }

    private val shown = MutableStateFlow<StoryPublishing>(StoryPublishing.Idle)
    val publishing: StateFlow<StoryPublishing> = shown.asStateFlow()

    /** File ids of the frames that are up already, for a second attempt. */
    private val files = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Videos that are up already, for a second attempt. */
    private val films = MutableStateFlow<Map<String, VideoShare>>(emptyMap())

    /** What went out already in this login. The tray may not know it yet. */
    private val sent = MutableStateFlow<Set<String>>(emptySet())

    private class Request(
        val path: String,
        val body: JsonObject,
        val kind: GameShareKind?,
    )

    suspend fun publish(
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult {
        if (!shown.compareAndSet(StoryPublishing.Idle, StoryPublishing.Sharing)) return StoryPublishResult.Busy
        val login = SessionGeneration.current
        try {
            (parcel.content as? StoryParcel.Content.Pictures)?.let { pictures ->
                uploadAll(pictures.frames)?.let { return StoryPublishResult.Failed(it) }
            }
            (parcel.content as? StoryParcel.Content.Video)?.let { video ->
                uploadVideo(video.clip)?.let { return StoryPublishResult.Failed(it) }
            }
            val request = request(parcel) ?: return StoryPublishResult.Failed(StoryProblem.UploadFailed)
            // A story that was still uploading must not appear under the next account.
            ensureSameAccount(login)
            shown.value = StoryPublishing.Sharing
            // Only now, so that a failed upload costs nobody their current story.
            val old = parcel.replaces
            if (old != null && !tray.isOver(old)) {
                val error = (tray.delete(old) as? AppResult.Failure)?.error
                if (error != null) return StoryPublishResult.Failed(publishProblem(error, null))
            }
            ensureSameAccount(login)
            return send(request, parcel, me)
        } finally {
            shown.value = StoryPublishing.Idle
        }
    }

    private fun request(parcel: StoryParcel): Request? = when (val content = parcel.content) {
        is StoryParcel.Content.Game ->
            Request(
                "stories",
                jsonBody("media" to content.share.body(), "caption" to content.caption, "duration_days" to parcel.days),
                content.share.kind,
            )

        is StoryParcel.Content.Video -> {
            val share = films.value[content.clip.id] ?: return null
            Request(
                "stories",
                jsonBody("video" to share.body(), "caption" to content.clip.caption, "duration_days" to parcel.days),
                null,
            )
        }

        is StoryParcel.Content.Pictures -> {
            val photos =
                content.frames.mapNotNull { frame ->
                    files.value[frame.id]?.let { jsonBody("upload_id" to it, "caption" to frame.caption) }
                }
            when {
                photos.isEmpty() || photos.size < content.frames.size -> null
                photos.size == 1 -> Request("stories", JsonObject(photos.single() + jsonBody("duration_days" to parcel.days)), null)
                else -> Request("stories/batch", jsonBody("photos" to photos, "duration_days" to parcel.days), null)
            }
        }
    }

    private suspend fun send(
        request: Request,
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult {
        val start = now()
        // With a plan there may be a story from a moment ago, and that is not this one.
        val known = sent.value + tray.own(me) + listOfNotNull(parcel.replaces)
        val answer =
            requests.tapped(isFinal = { it.isStoryLimit }) {
                api.post(request.path, request.body) { row -> row.texts("ids").ifEmpty { listOfNotNull(row.id("id")) }.ifEmpty { null } }
            }
        val ids = answer.getOrNull() ?: findLost(answer, known, start, me)
        if (ids != null) {
            sent.update { it + ids }
            files.value = emptyMap()
            films.value = emptyMap()
            tray.refresh()
            return StoryPublishResult.Published(ids.toImmutableList())
        }
        val error = (answer as? AppResult.Failure)?.error ?: return StoryPublishResult.Failed(StoryProblem.Other)
        val problem = publishProblem(error, request.kind)
        // An upload the server does not know has to go up again.
        if (problem == StoryProblem.UploadFailed) {
            files.value = emptyMap()
            films.value = emptyMap()
        }
        // Somebody published on another device. Then the composer can say how many places are left.
        if (problem == StoryProblem.Limit || problem is StoryProblem.TooMany) tray.refresh()
        return StoryPublishResult.Failed(problem)
    }

    /**
     * The request left and nobody knows what became of it. The server can not recognize a
     * repetition, so this looks for the story instead of sending it again.
     */
    private suspend fun findLost(
        answer: AppResult<*, AppError>,
        known: Set<String>,
        start: Instant,
        me: String?,
    ): List<String>? {
        val error = (answer as? AppResult.Failure)?.error ?: return null
        val mayHaveArrived = error.isOffline || (error.status ?: 500) >= 500
        if (!mayHaveArrived || me == null) return null
        repeat(2) { attempt ->
            // It may still be on its way into the lists.
            if (attempt > 0) delay(2.seconds)
            val found =
                tray
                    .fetch()
                    .orEmpty()
                    // Clocks of phones and servers are never quite the same.
                    .filter { it.user.id == me && it.id !in known && it.createdAt >= start - 20.seconds }
            if (found.isNotEmpty()) return found.map { it.id }
        }
        return null
    }

    // Uploading

    /** Three at a time: more would fill the memory of a phone and the line of a slow network. */
    private suspend fun uploadAll(frames: List<StoryFrame>): StoryProblem? {
        val shares = MutableStateFlow(frames.map { if (it.id in files.value) 1f else 0f })
        val problems = MutableStateFlow<Map<Int, StoryProblem>>(emptyMap())

        fun report(
            index: Int,
            share: Float,
        ) {
            shares.update { all -> all.mapIndexed { at, old -> if (at == index) maxOf(old, share) else old } }
            val all = shares.value
            shown.value = StoryPublishing.Uploading(all.sum() / all.size.coerceAtLeast(1), all.count { it >= 1f }, all.size)
        }
        report(-1, 0f)
        coroutineScope {
            val line = Semaphore(3)
            frames.forEachIndexed { index, frame ->
                if (frame.id in files.value) return@forEachIndexed
                launch {
                    line.withPermit {
                        // Nothing new starts after a failure. What is running goes on to its end.
                        if (problems.value.isNotEmpty()) return@withPermit
                        // The last step belongs to the answer with the file id.
                        val problem = uploadOne(frame) { report(index, minOf(it, 0.98f)) }
                        if (problem == null) report(index, 1f) else problems.update { it + (index to problem) }
                    }
                }
            }
        }
        val (index, problem) =
            problems.value.entries
                .minByOrNull { it.key }
                ?.toPair() ?: return null
        return if (problem == StoryProblem.UploadFailed && frames.size > 1) StoryProblem.PhotoFailed(index) else problem
    }

    private suspend fun uploadOne(
        frame: StoryFrame,
        onProgress: (Float) -> Unit,
    ): StoryProblem? {
        val picture = frame.picture() ?: return StoryProblem.UploadFailed
        return when (val answer = uploads.upload(picture, UploadKind.Story, onProgress)) {
            is AppResult.Success -> {
                files.update { it + (frame.id to answer.value.id) }
                null
            }

            is AppResult.Failure -> uploadProblem(answer.error)
        }
    }

    private suspend fun uploadVideo(clip: StoryClip): StoryProblem? {
        if (clip.id in films.value) return null
        shown.value = StoryPublishing.Uploading(0f, 0, 1)
        return when (val answer = clip.upload { share -> shown.value = StoryPublishing.Uploading(share.coerceIn(0f, 0.98f), 0, 1) }) {
            is StoryClipUploadResult.Success -> {
                films.update { it + (clip.id to answer.share) }
                shown.value = StoryPublishing.Uploading(1f, 1, 1)
                null
            }

            is StoryClipUploadResult.Failed -> answer.problem
        }
    }

    fun clear() {
        files.value = emptyMap()
        films.value = emptyMap()
        sent.value = emptySet()
    }
}
