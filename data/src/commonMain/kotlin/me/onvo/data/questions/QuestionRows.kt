package me.onvo.data.questions

import me.onvo.data.api.JsonRow
import me.onvo.data.people.author
import me.onvo.data.posts.postMedia
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SenderHint
import me.onvo.domain.questions.SenderLocation
import me.onvo.domain.questions.SentStatus

/** A row of `GET posts/inbox` and `GET posts/sent`. */
internal fun JsonRow.question(): Question = Question(
    id = id("id") ?: missing("id"),
    createdAt = date("created_at") ?: missing("created_at"),
    body = string("body"),
    person = person("author"),
    // Never name a sender the server did not clearly name.
    isAnonymous = flag("is_anonymous", or = true),
    isSeen = flag("is_seen", or = false),
    isArchived = flag("is_archived", or = false),
    isFlagged = flag("flagged", or = false),
    flaggedReason = text("flagged_reason"),
    media = postMedia(),
    about = about(),
    senderKey = text("sender_vuse"),
    isSenderBlocked = flag("sender_muted", or = false),
    hint =
        row("sender_hint")?.let { hint ->
            if (hint.string("state") != "revealed") {
                SenderHint.Locked
            } else {
                SenderHint.Revealed(hint.id("id"), hint.text("country"), hint.text("device"))
            }
        },
    sent = row("sent_status")?.sentStatus(),
    postId = id("post_id"),
)

private fun JsonRow.about(): Question.AboutPost? {
    val quote = row("quote")
    return Question.AboutPost(
        messageId = id("quote_message_id") ?: return null,
        postId = quote?.id("post_id"),
        body = quote?.string("body"),
        isAnonymous = quote?.flag("is_anonymous") ?: false,
        author = quote?.person("author"),
    )
}

private fun JsonRow.sentStatus(): SentStatus {
    val receipt = row("receipt")
    val delivery =
        when {
            receipt?.string("state") != "revealed" -> null
            // A state this build does not know is at least "sent".
            else -> receipt.enum<SentStatus.Delivery>("status") ?: SentStatus.Delivery.Sent
        }
    return SentStatus(answered = flag("answered", or = false), delivery = delivery)
}

/** Somebody without an ID costs the name and not the question. */
private fun JsonRow.person(key: String): Author? = row(key)?.takeIf { it.id("id") != null }?.author()

/** `GET messages/:id/sender-location`. */
internal fun JsonRow.senderLocation() = SenderLocation(
    country = text("country"),
    city = text("city"),
    latitude = double("lat"),
    longitude = double("lng"),
    isPrecise = flag("precise", or = false),
)
