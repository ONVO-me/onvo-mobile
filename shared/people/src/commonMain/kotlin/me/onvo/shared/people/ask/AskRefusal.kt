package me.onvo.shared.people.ask

import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.planReason
import me.onvo.core.error.status

/** Why a question was not delivered, in words that say what to do about it. */
enum class AskRefusal(
    val key: String,
) {
    /** Too long, empty, or words that the other side or ONVO does not take. */
    Content("ask.box.error.content"),

    /** The other side takes no questions at all now. */
    Closed("ask.box.error.closed"),
    FollowedOnly("ask.closed.followed"),

    /** Guests can not ask here, but everybody with an account can. */
    MembersOnly("ask.closed.members"),
    VerifiedOnly("ask.closed.verified"),
    Region("ask.closed.region"),

    /** The words would arrive, but not with this kind of attachment. */
    Attachment("ask.closed.attachment"),
    Unavailable("ask.box.error.unavailable"),
    Limited("ask.box.error.limited"),
    Offline("ask.error.offline"),
    Upload("settings.profileForm.uploadError"),

    /** The account has no room for another picture. */
    Storage("ask.error.storage"),
    Other("publicAsk.error"),
    ;

    /** Nothing the person can change in the question would help. */
    val isClosed: Boolean get() = this in setOf(Closed, FollowedOnly, MembersOnly, VerifiedOnly, Region)

    companion object {
        fun of(error: AppError): AskRefusal = when {
            error.isOffline -> Offline
            else ->
                when (error.status) {
                    400, 422 -> Content
                    403 -> closed(error.refusal?.message.orEmpty())
                    404 -> Unavailable
                    429 -> Limited
                    else -> Other
                }
        }

        fun ofUpload(error: AppError): AskRefusal = when {
            error.isOffline -> Offline
            error.planReason != null -> Storage
            error.status == 429 -> Limited
            else -> Upload
        }

        /** The API has one code for all of these and tells them apart only in its English message. */
        private fun closed(message: String): AskRefusal {
            fun says(words: String) = message.contains(words, ignoreCase = true)
            return when {
                says("people they follow") -> FollowedOnly
                says("registered accounts") -> MembersOnly
                says("verified accounts") -> VerifiedOnly
                says("your region") -> Region
                says("kind of attachment") -> Attachment
                else -> Closed
            }
        }
    }
}
