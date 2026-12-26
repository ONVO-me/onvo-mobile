package me.onvo.feature.player.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The short messages inside the player: one at a time, and each for a moment. */
class PlayNotices(
    private val scope: CoroutineScope,
    private val time: PlayTime = PlayTime(),
    private val isScreenReaderOn: () -> Boolean = { false },
) {
    private val shown = MutableStateFlow<PlayNotice?>(null)
    val current: StateFlow<PlayNotice?> = shown.asStateFlow()

    /** Waits until a message with a button is gone. */
    private var next: PlayNotice? = null

    /** Nobody has read this one yet, because the player was outside the app. */
    private var missed: PlayNotice? = null
    private var timer: Job? = null

    /** Takes the place of whatever is there. Null clears it, and what waits behind it. */
    fun show(notice: PlayNotice?) {
        timer?.cancel()
        next = null
        shown.value = notice
        if (notice == null) return
        timer =
            scope.launch {
                time.sleep(notice.stay(isScreenReaderOn()))
                dismiss()
            }
    }

    /** For news that can wait. It does not take a button away that is about to be tapped. */
    fun offer(notice: PlayNotice) {
        if (shown.value?.action == null) show(notice) else next = notice
    }

    /** The message was read or answered. The one behind it follows. */
    fun dismiss() = show(next)

    fun keepForReturn(notice: PlayNotice) {
        missed = notice
    }

    /** What happened outside the app, once. */
    fun takeMissed(): PlayNotice? = missed.also { missed = null }

    fun stop() {
        missed = null
        show(null)
    }
}
