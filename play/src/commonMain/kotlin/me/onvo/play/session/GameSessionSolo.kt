package me.onvo.play.session

import kotlinx.coroutines.launch
import me.onvo.play.json.RawJSON

// Playing alone: one save, kept in memory and written to the store in the background.

internal sealed interface SoloChange {
    data class Store(
        val save: RawJSON,
    ) : SoloChange

    data object Clear : SoloChange
}

internal suspend fun GameSession.resetSolo() {
    loadSolo()
    if (link != null || isClosed) return
    sessionID = makeID()
    soloSave = null
    soloVersion = 0
    write(SoloChange.Clear)
    writing?.join()
}

internal suspend fun GameSession.loadSolo() {
    if (isSoloLoaded) return
    val stored = soloLoading.await()
    // Another caller may have been faster, and the game may have saved since.
    if (isSoloLoaded) return
    isSoloLoaded = true
    keep(stored)
}

/** A saved `null` is what a game has before its first save. */
private fun GameSession.keep(save: RawJSON?) {
    soloSave = save?.takeUnless { it.isNull }
}

internal fun GameSession.saveSolo(save: RawJSON) {
    keep(save)
    soloVersion += 1
    write(SoloChange.Store(save))
    sendView()
}

/** One write at a time, in order. A save that is already replaced by a newer one is skipped. */
private fun GameSession.write(change: SoloChange) {
    unwritten = change
    if (writing != null) return
    writing =
        scope.launch {
            try {
                while (true) {
                    val next = unwritten ?: break
                    unwritten = null
                    when (next) {
                        is SoloChange.Store -> soloStore.store(next.save)
                        SoloChange.Clear -> soloStore.clear()
                    }
                }
            } finally {
                writing = null
            }
        }
}
