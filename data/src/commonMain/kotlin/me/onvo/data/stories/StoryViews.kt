package me.onvo.data.stories

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.session.untilAccountChanges
import me.onvo.domain.stories.Story

/**
 * Tells the server which stories were seen: each one once, the newest first, and only as fast as
 * [StoryRequests] allows.
 */
internal class StoryViews(
    scope: CoroutineScope,
    private val requests: StoryRequests,
    private val now: () -> Instant = { Clock.System.now() },
    private val send: suspend (String) -> EmptyResult<AppError>,
    /** The server does not have this story any more. */
    private val isGone: (String) -> Unit,
) {
    private data class Line(
        val waiting: List<Story> = emptyList(),
        val known: Set<String> = emptySet(),
    )

    private val line = MutableStateFlow(Line())
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (signal in wake) while (line.value.waiting.isNotEmpty()) sendNext()
        }
    }

    fun add(story: Story) {
        line.update { if (story.id in it.known) it else Line(it.waiting + story, it.known + story.id) }
        wake.trySend(Unit)
    }

    fun clear() {
        line.value = Line()
    }

    private suspend fun sendNext() {
        var story: Story? = null
        val answer =
            untilAccountChanges {
                requests.quiet {
                    // The newest one when its turn comes, which may be a later one than now.
                    story = takeNewest()
                    story?.let { send(it.id) } ?: AppResult.success(Unit)
                }
            }
        val error = (answer as? AppResult.Failure)?.error ?: return
        val next = story ?: return
        if (error.isNotFound) isGone(next.id)
        // It still counts when the network is back or the server has time again.
        if (error.isOffline || error.status == 429) line.update { it.copy(waiting = listOf(next) + it.waiting) }
        if (error.isOffline) delay(10.seconds)
    }

    private fun takeNewest(): Story? {
        var newest: Story? = null
        line.update { all ->
            val running = all.waiting.filterNot { it.hasEnded(now()) }
            newest = running.lastOrNull()
            all.copy(waiting = running.dropLast(1))
        }
        return newest
    }
}
