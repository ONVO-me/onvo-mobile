package me.onvo.domain.build

import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status

/**
 * Why something about an own game did not work. The server's English sentences only choose between
 * texts of the app. [textKey] says it to the person.
 */
enum class ProjectFailure(
    val textKey: String,
) {
    Offline("studio.error.connection"),
    Missing("studio.error.missing"),

    /** Only a full account can build games. */
    Account("studio.error.account"),
    Exists("studio.error.exists"),
    GameLimit("studio.error.gameLimit"),
    BuildLimit("studio.error.buildLimit"),

    /** Edited somewhere else since it was read. */
    Conflict("studio.error.draftChanged"),

    /** Something else was published since. */
    LiveChanged("studio.impact.stale"),
    ChangesRequested("studio.store.result.changes"),
    Busy("studio.error.busy"),

    /** The files are not ready on the server yet. */
    NotReady("studio.error.wait"),
    Wait("studio.error.wait"),
    Files("studio.error.files"),
    Server("studio.error.server"),
    Image("studio.art.error.upload"),

    /** A picture of the edit is not part of the saved listing any more. */
    ImageGone("studio.error.draftChanged"),
    Minimum("studio.players.minimum.error"),
    SameCollection("studio.players.data.duplicate"),
    Invalid("studio.error.invalid"),
    ConfirmLive("studio.error.confirmLive"),

    /** The newest version still differs after making one from the saved listing. */
    DraftMoved("studio.link.draftChanged"),
    ;

    /** The answer is missing, or a gateway gave up waiting for it. The work may be done. */
    val isUnclear: Boolean get() = this == Offline || this == Server

    companion object {
        fun of(error: AppError): ProjectFailure {
            fun says(words: String): Boolean = error.refusal?.says(words) == true
            return when (error.status) {
                null -> if (error.isOffline) Offline else Server
                400 ->
                    when {
                        says("confirm the live") -> ConfirmLive
                        says("invalid_upload") || error.refusal?.code == "invalid_upload" -> Image
                        else -> Invalid
                    }
                401, 403, 404 -> if (error.status == 403 && says("active account")) Account else Missing
                409 -> conflict(::says)
                422 ->
                    when {
                        says("no longer in draft") -> ImageGone
                        says("game image") -> Image
                        says("minimum players") || says("two seats") -> Minimum
                        says("collection names") -> SameCollection
                        else -> Invalid
                    }
                429 -> Wait
                in 500..599 -> if (says("game files") || says("game file storage")) Files else Server
                else -> Invalid
            }
        }

        private fun conflict(says: (String) -> Boolean): ProjectFailure = when {
            says("already registered") || says("reserved") -> Exists
            says("game limit") -> GameLimit
            says("release limit") -> BuildLimit
            says("live release changed") -> LiveChanged
            says("changes requested") -> ChangesRequested
            says("already in progress") -> Busy
            says("wait for a ready") -> NotReady
            else -> Conflict
        }
    }
}
