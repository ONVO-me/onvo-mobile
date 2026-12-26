package me.onvo.feature.compose.logic

import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.core.error.isOffline
import me.onvo.core.error.planReason
import me.onvo.core.error.serverMessage
import me.onvo.core.error.status
import me.onvo.domain.games.GameShareKind

/** Why something was not posted, as far as somebody can do something about it. */
enum class PublishProblem(
    /** What to tell the person. */
    val textKey: String,
) {
    /** The room closed, filled up or was locked meanwhile. */
    RoomGone("invite.card.roomEnded"),

    /** The game, the film or the song is no longer there. */
    AttachmentGone("compose.problem.attachment"),

    /** The post that was to be quoted is no longer there, or no longer public. */
    QuoteGone("compose.problem.quote"),

    /** The photo is damaged, or the server does not take it. */
    UploadFailed("feed.composer.uploadFailed"),

    /** The storage of the account is full. A larger plan or deleting helps. */
    StorageFull("stories.composer.storageFull"),

    /** No more uploads this month. */
    MonthlyFull("stories.composer.monthlyFull"),

    TooFast("compose.problem.tooFast"),
    Offline("toast.networkError"),
    SignedOut("compose.problem.signedOut"),
    Other("compose.problem.other"),
    ;

    /** Without its card the post can go out. */
    val losesCard: Boolean get() = this == RoomGone || this == AttachmentGone

    val wantsPlan: Boolean get() = this == StorageFull || this == MonthlyFull

    companion object {
        fun ofUpload(error: AppError): PublishProblem = when {
            error.planReason == PlanReason.MonthlyUploads -> MonthlyFull
            error.planReason == PlanReason.Storage -> StorageFull
            error.isOffline -> Offline
            else ->
                when (error.status) {
                    401 -> SignedOut
                    403 -> StorageFull
                    429 -> TooFast
                    else -> UploadFailed
                }
        }

        fun of(
            error: AppError,
            card: SavedCard?,
            isQuote: Boolean = false,
        ): PublishProblem {
            val status = error.status
            return when {
                error.isOffline -> Offline
                status == 429 -> TooFast
                status == 401 -> SignedOut
                isLostUpload(error, card) -> UploadFailed
                isQuote && (status == 404 || status == 403 || status == 410) -> QuoteGone
                card is SavedCard.Game && status in GONE ->
                    if (card.game.kind == GameShareKind.Room.wire) RoomGone else AttachmentGone
                card is SavedCard.Catalog && status == 404 -> AttachmentGone
                else -> Other
            }
        }

        /** The server does not know the uploaded file any more. It is the only refusal that says so in its message. */
        fun isLostUpload(
            error: AppError,
            card: SavedCard?,
        ): Boolean = card is SavedCard.Picture && error.status == 400 && error.serverMessage == "invalid_upload"

        private val GONE = setOf(404, 409, 422)
    }
}
