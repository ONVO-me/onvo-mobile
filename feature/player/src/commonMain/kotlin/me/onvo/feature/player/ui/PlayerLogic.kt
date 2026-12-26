package me.onvo.feature.player.ui

import me.onvo.feature.player.session.HostReturn
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayNotice
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.session.RoomEnding
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.play.contract.ReleaseNotice

/** The way on from a game that is not running. Every failure can also be closed. */
enum class FailureAction {
    Reload,
    Retry,
    SignIn,
    ;

    companion object {
        /** Null when nothing but closing helps. */
        fun of(failure: PlayFailure): FailureAction? = when (failure) {
            PlayFailure.StartFailed, PlayFailure.Stopped, PlayFailure.Service -> Reload
            PlayFailure.Offline, PlayFailure.StorageFull -> Retry
            PlayFailure.SignIn -> SignIn
            PlayFailure.Missing, PlayFailure.Region -> null
        }
    }
}

/** Time left, always written left to right with Latin digits. */
object Countdown {
    fun seconds(
        deadlineMillis: Long,
        nowMillis: Long,
    ): Int = ((deadlineMillis - nowMillis + 999).floorDiv(1000)).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()

    /** `m:ss` */
    fun text(seconds: Int): String = "${seconds / 60}:" + (seconds % 60).toString().padStart(2, '0')

    /** Spoken only now and then, not every second. */
    fun isSpoken(seconds: Int): Boolean = seconds == 60 || seconds == 30 || seconds == 10
}

/** The one line under the controls. The most urgent one wins. */
sealed interface PlayerBanner {
    data class Release(
        val release: ReleaseNotice,
    ) : PlayerBanner

    data class OwnRoom(
        val hostReturn: HostReturn,
    ) : PlayerBanner

    data class HostAway(
        val hostReturn: HostReturn,
    ) : PlayerBanner

    data class Ending(
        val ending: RoomEnding,
    ) : PlayerBanner

    data class Waiting(
        val entry: RoomEntryState,
    ) : PlayerBanner

    data class Notice(
        val notice: PlayNotice,
    ) : PlayerBanner

    companion object {
        fun of(
            release: ReleaseNotice? = null,
            hostReturn: HostReturn? = null,
            ending: RoomEnding? = null,
            entry: RoomEntryState = RoomEntryState.Idle,
            notice: PlayNotice? = null,
        ): PlayerBanner? = when {
            release != null -> Release(release)
            // It leads somewhere and stays only for seconds, the others are still there after it.
            notice?.action != null -> Notice(notice)
            hostReturn != null -> if (hostReturn.isMine) OwnRoom(hostReturn) else HostAway(hostReturn)
            ending != null -> Ending(ending)
            entry.isBusy -> Waiting(entry)
            notice != null -> Notice(notice)
            else -> null
        }

        /** With the sheet open, the sheet shows waiting and messages itself. */
        fun of(
            session: PlaySessionState,
            dismissed: RoomEnding?,
        ): PlayerBanner? {
            val isOpen = session.panel != null
            return of(
                release = session.release,
                hostReturn = session.hostReturn?.takeUnless { isOpen && it.isMine },
                ending = session.ending?.takeUnless { isOpen || it == dismissed },
                entry = if (isOpen) RoomEntryState.Idle else session.entry,
                notice = session.notice?.takeUnless { isOpen },
            )
        }
    }
}
