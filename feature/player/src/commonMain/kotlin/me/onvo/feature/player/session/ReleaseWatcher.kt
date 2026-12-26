package me.onvo.feature.player.session

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.ReleaseNotice

/**
 * Knows when a newer build of the running game is live. In a room the room's own socket says so.
 * Outside of one, a quiet stream does.
 */
class ReleaseWatcher(
    private val scope: CoroutineScope,
    private val follow: (game: String) -> Flow<ReleaseNotice>,
    private val time: PlayTime = PlayTime(),
    private val pauseBetweenStreams: () -> Duration = { Random.nextInt(30, 61).seconds },
) {
    private val news = MutableStateFlow<ReleaseNotice?>(null)
    val notice: StateFlow<ReleaseNotice?> = news.asStateFlow()

    /** The announced restart is due. */
    var onRestart: () -> Unit = {}

    private var game: PlayGame? = null
    private var dismissed: Int? = null
    private var stream: Job? = null
    private var countdown: Job? = null

    /** The build that runs now. Private builds have no releases, so null ends everything. */
    fun run(game: PlayGame?) {
        stop()
        this.game = game?.takeIf { !it.isPreview && it.version != null }
    }

    /** Streams only while the game runs alone in front of the player. */
    fun setStreaming(wanted: Boolean) {
        val game = game
        if (!wanted || game == null || countdown != null) {
            stream?.cancel()
            stream = null
            return
        }
        if (stream != null) return
        stream =
            scope.launch {
                // Right after the start a player often enters a room, which needs no stream.
                var pause = 1200.milliseconds
                while (true) {
                    time.sleep(pause)
                    try {
                        follow(game.id).collect(::receive)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: PlayCatalog.NoReleases) {
                        return@launch
                    } catch (_: Exception) {
                        // A connection that failed is tried again as slowly as one that ended.
                    }
                    pause = pauseBetweenStreams()
                }
            }
    }

    fun receive(new: ReleaseNotice) {
        if (new.version == (game ?: return).version || countdown != null) return
        if (new.reloadAt == null) {
            if (new.version != dismissed) news.value = new
            return
        }
        // The announced moment is in the time of the server, and the clock of a phone can be off by
        // any amount. The notice arrives at once, and nothing ends on the server at that moment, so
        // everybody gets the full warning from here on.
        news.value = ReleaseNotice(new.version, reloadAt = (time.now() + FULL_COUNTDOWN.inWholeMilliseconds).toDouble())
        countdown =
            scope.launch {
                time.sleep(FULL_COUNTDOWN)
                onRestart()
            }
        setStreaming(false)
    }

    /** Later. A restart that is already announced can not be put off. */
    fun dismiss() {
        val notice = news.value ?: return
        if (notice.reloadAt != null) return
        dismissed = notice.version
        news.value = null
    }

    fun stop() {
        game = null
        stream?.cancel()
        stream = null
        countdown?.cancel()
        countdown = null
        news.value = null
    }

    private companion object {
        /** What the server gives everybody before a restart. */
        val FULL_COUNTDOWN = 15.seconds
    }
}
