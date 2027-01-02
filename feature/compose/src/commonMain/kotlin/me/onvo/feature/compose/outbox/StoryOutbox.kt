package me.onvo.feature.compose.outbox

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryClip
import me.onvo.domain.stories.StoryFrame
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.store.isInLine
import me.onvo.feature.compose.story.SavedParcel
import me.onvo.feature.compose.story.SavedStory
import me.onvo.feature.compose.story.StoryFilmUpload
import me.onvo.feature.compose.story.StoryProblems
import me.onvo.feature.compose.story.StoryWords
import me.onvo.platform.media.PlatformMedia

sealed interface StoryNews {
    data class Published(
        val count: Int,
    ) : StoryNews

    data class Failed(
        val id: String,
        val problem: StoryProblem,
    ) : StoryNews

    data class Waiting(
        val id: String,
    ) : StoryNews
}

/**
 * Sends finished stories. The pictures lie on the [shelf] until the server has them. The repository
 * shows the progress at the own ring.
 */
class StoryOutbox(
    private val shelf: Shelf<SavedStory>,
    private val stories: StoriesRepository,
    private val session: SessionStore,
    private val scope: CoroutineScope,
    private val runner: OutboxRunner,
    private val now: () -> Instant = { Clock.System.now() },
    private val uploads: UploadsRepository? = null,
) {
    private val newsFlow = MutableSharedFlow<StoryNews>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val news: SharedFlow<StoryNews> = newsFlow.asSharedFlow()

    private val line = Mutex()

    suspend fun send(entry: Saved<SavedStory>) {
        shelf.put(entry.copy(status = Status.Queued))
        wake()
    }

    fun retry(id: String) {
        scope.launch {
            shelf.update(id) { if (it.status is Status.Failed && it.content.parcel != null) it.copy(status = Status.Queued) else it }
            wake()
        }
    }

    fun wake() {
        runner.schedule()
        scope.launch { drain() }
    }

    /** Returns false when it has to try again later. */
    suspend fun drain(): Boolean = line.withLock {
        val me = session.me ?: return false
        shelf.open(me.id)
        var next = nextInLine()
        while (next != null) {
            if (!deliver(next, me.id)) {
                newsFlow.tryEmit(StoryNews.Waiting(next.id))
                return false
            }
            next = nextInLine()
        }
        true
    }

    private fun nextInLine(): Saved<SavedStory>? = shelf.entries.value.lastOrNull { it.isInLine }

    private suspend fun deliver(
        entry: Saved<SavedStory>,
        me: String,
    ): Boolean {
        val finished =
            entry.content.parcel ?: run {
                shelf.update(entry.id) { it.copy(status = Status.Draft) }
                return true
            }
        val before = (entry.status as? Status.Sending)?.since?.let(Instant::fromEpochMilliseconds)
        if (before != null) {
            when (arrived(entry.content, me, before)) {
                true -> return published(entry.id, count(finished))
                null -> return false
                false -> Unit
            }
        }
        shelf.update(entry.id) { it.copy(status = Status.Sending(now().toEpochMilliseconds())) } ?: return true
        val parcel = parcel(entry.content, finished) ?: return failed(entry.id, StoryProblem.Other)
        while (true) {
            when (val answer = stories.publish(parcel, me)) {
                is StoryPublishResult.Published -> return published(entry.id, answer.ids.size)
                // Another story is on its way, from somewhere else in the app.
                StoryPublishResult.Busy -> delay(BUSY)
                is StoryPublishResult.Failed ->
                    return if (answer.problem == StoryProblem.Offline) false else failed(entry.id, answer.problem)
            }
        }
    }

    /** A story that was sent before the app ended may be live. Null when nobody can tell now. */
    private suspend fun arrived(
        story: SavedStory,
        me: String,
        since: Instant,
    ): Boolean? {
        stories.refresh(StoriesRepository.Reason.Changed)
        val tray = stories.tray.value
        if (tray.error != null || !tray.isLoaded) return null
        val caption = captions(story).firstOrNull()
        return tray.stories.any {
            it.user.id == me && it.createdAt >= since - TOLERANCE && it.caption?.trim().orEmpty() == caption.orEmpty()
        }
    }

    private fun captions(story: SavedStory): List<String?> = when {
        story.kind == SavedStory.Kind.Game -> listOf(StoryWords.joined(story.words))
        story.parcel?.video != null -> listOf(story.parcel.video.caption)
        else ->
            story.parcel
                ?.frames
                .orEmpty()
                .map { it.caption }
    }

    private fun count(parcel: SavedParcel): Int = parcel.frames.size.coerceAtLeast(1)

    private fun parcel(
        story: SavedStory,
        finished: SavedParcel,
    ): StoryParcel? {
        val video = finished.video
        val content =
            when {
                story.kind == SavedStory.Kind.Game ->
                    StoryParcel.Content.Game((story.game ?: return null).ref.share, StoryWords.joined(story.words))
                video != null -> {
                    val repo = uploads ?: return null
                    StoryParcel.Content.Video(
                        StoryClip(video.id, video.caption) { onProgress ->
                            StoryFilmUpload.send(
                                clip = video,
                                posterBytes = { video.posterFile?.let { shelf.read(it) } },
                                overlayBytes = { video.overlayFile?.let { shelf.read(it) } },
                                uploads = repo,
                                onProgress = onProgress,
                            )
                        },
                    )
                }
                else ->
                    StoryParcel.Content.Pictures(
                        finished.frames
                            .map { frame -> StoryFrame(frame.file, frame.caption) { shelf.read(frame.file) } }
                            .toImmutableList(),
                    )
            }
        return StoryParcel(content, finished.days, finished.replaces)
    }

    private suspend fun published(
        id: String,
        count: Int,
    ): Boolean {
        shelf[id]?.content?.parcel?.video?.file?.let { PlatformMedia.files.deleteFile(it) }
        shelf.remove(id)
        newsFlow.tryEmit(StoryNews.Published(count))
        return true
    }

    private suspend fun failed(
        id: String,
        problem: StoryProblem,
    ): Boolean {
        shelf.update(id) { it.copy(status = Status.Failed(StoryProblems.write(problem))) }
        newsFlow.tryEmit(StoryNews.Failed(id, problem))
        return true
    }

    private companion object {
        val BUSY = 2.seconds
        val TOLERANCE = 20.seconds
    }
}
