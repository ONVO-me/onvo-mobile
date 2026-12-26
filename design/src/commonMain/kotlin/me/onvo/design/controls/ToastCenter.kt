package me.onvo.design.controls

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The messages of the app, one at a time. Screens take it from [LocalToasts], and [OnvoSheetHost] shows them
 * above everything, sheets included. Call it on the main thread.
 *
 * ```kotlin
 * toasts.success(tr("post.deleted"), Toast.Action(tr("common.undo")) { … })
 * ```
 */
@Stable
class ToastCenter(
    private val time: TimeSource = TimeSource.Monotonic,
) {
    var current by mutableStateOf<Toast?>(null)
        private set

    private var waiting = emptyList<Toast>()
    private var shownAt: TimeMark = time.markNow()
    private var isHeld = false
    private var lastId = 0L

    /** Changes whenever the current message has a new time to leave. */
    internal var schedule by mutableIntStateOf(0)
        private set
    private var leavesAt: TimeMark? = null

    /** Finding a button takes longer with TalkBack. The host sets it. */
    internal var needsTime = false

    fun error(message: String) = show(Toast(message, style = Toast.Style.Error))

    fun success(
        message: String,
        action: Toast.Action? = null,
    ) = show(Toast(message, style = Toast.Style.Success, action = action))

    fun info(
        message: String,
        action: Toast.Action? = null,
    ) = show(Toast(message, style = Toast.Style.Info, action = action))

    /** Shows or updates work that goes on. Give the result back as [id] for the next step and for [dismiss]. */
    fun progress(
        message: String,
        fraction: Float?,
        id: Long = 0,
    ): Long = show(Toast(message, progress = Toast.Progress(fraction?.coerceIn(0f, 1f)), id = id))

    /** Returns the ID of the message, for [dismiss]. A toast with the ID of a shown one takes its place. */
    fun show(toast: Toast): Long {
        if (toast.title.isBlank()) return 0
        val current = current
        if (toast.id != 0L && toast.id != current?.id) {
            val index = waiting.indexOfFirst { it.id == toast.id }
            if (index >= 0) {
                waiting = waiting.toMutableList().also { it[index] = toast }
                return toast.id
            }
        }
        if (current == null) return present(toast.withId())
        if (toast.id == current.id || toast.saysTheSameAs(current)) {
            // Five failed likes are one message that stays a little longer. The new one takes the
            // old one's place, so an Undo always belongs to the last change.
            return present(toast.copy(id = current.id), isUpdate = true)
        }
        val next = toast.withId()
        // After a burst only the latest news is still worth reading.
        waiting = (waiting.filterNot { it.saysTheSameAs(toast) } + next).takeLast(MAX_WAITING)
        // News waits behind the current message, but not for long.
        leaveIn((shortestStay(current) - shownAt.elapsedNow()).coerceAtLeast(Duration.ZERO))
        return next.id
    }

    /** Ends the current message, or a certain one if it is still there. */
    fun dismiss(id: Long? = null) {
        if (id == null || id == current?.id) advance() else waiting = waiting.filterNot { it.id == id }
    }

    /** A message does not leave while a finger is on it. */
    internal fun hold() {
        isHeld = true
        leavesAt = null
        schedule++
    }

    internal fun release() {
        isHeld = false
        current?.let { leaveIn(if (waiting.isEmpty()) stay(it) else shortestStay(it)) }
    }

    /** Time until the current message leaves, or null while it stays. */
    internal fun timeLeft(): Duration? = leavesAt?.let { -it.elapsedNow() }?.coerceAtLeast(Duration.ZERO)

    internal fun advance() {
        val next = waiting.firstOrNull()
        waiting = waiting.drop(1)
        if (next != null) {
            present(next)
        } else {
            current = null
            leavesAt = null
            schedule++
        }
    }

    private fun Toast.withId() = if (id != 0L) this else copy(id = ++lastId)

    private fun present(
        toast: Toast,
        isUpdate: Boolean = false,
    ): Long {
        // The finger was on the message before this one.
        if (!isUpdate) isHeld = false
        current = toast
        shownAt = time.markNow()
        leaveIn(if (waiting.isEmpty()) stay(toast) else shortestStay(toast))
        return toast.id
    }

    private fun leaveIn(delay: Duration) {
        leavesAt = if (isHeld || delay == Duration.INFINITE) null else time.markNow() + delay
        schedule++
    }

    /** Long enough to read, and to reach the button when there is one. */
    private fun stay(toast: Toast): Duration {
        if (toast.progress != null) return Duration.INFINITE
        val length = toast.title.length + (toast.detail?.length ?: 0)
        val reading = (1.4 + length * 0.05).coerceIn(2.6, 7.0)
        return when {
            toast.action == null -> reading.seconds
            needsTime -> 15.seconds
            else -> reading.coerceAtLeast(5.0).seconds
        }
    }

    /** How long a message stays when others wait. An Undo must still be possible to hit. */
    private fun shortestStay(toast: Toast): Duration = when {
        toast.action == null -> 1.8.seconds
        needsTime -> stay(toast)
        else -> 4.seconds
    }

    private companion object {
        const val MAX_WAITING = 3
    }
}

/** The messages of the app. Without a host, as in tests of a screen, they go nowhere. */
val LocalToasts = staticCompositionLocalOf { ToastCenter() }
