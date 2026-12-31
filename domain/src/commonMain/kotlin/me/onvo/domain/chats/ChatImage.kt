package me.onvo.domain.chats

import kotlin.time.Instant

/** A photo attached to a chat message. */
data class ChatImage(
    /** Bubble-sized CDN URL (`variants["chat"]`), empty while still local. */
    val url: String = "",
    /** Full-screen viewer CDN URL (`variants["chat_large"]`). */
    val largeUrl: String = url,
    val width: Int = 0,
    val height: Int = 0,
    /** Local filename inside `onvo-chat-pictures` while queued in the outbox. */
    val localFile: String? = null,
) {
    /** Clamped bubble aspect ratio matching iOS `ChatImage.bubbleRatio`. */
    val bubbleRatio: Float
        get() = (maxOf(width, 1).toDouble() / maxOf(height, 1).toDouble()).coerceIn(0.62, 1.9).toFloat()
}

/** Whether the viewer may send photos in this chat (`GET dms/{user}` / `groups/{id}/messages` -> `images`). */
enum class ImageAccess(
    val wire: String,
) {
    Open("open"),
    Plus("plus"),
    Closed("closed"),
    ;

    companion object {
        fun of(wire: String?): ImageAccess? = entries.firstOrNull { it.wire == wire }
    }
}

/** Rolling 24-hour free DM photo quota (`image_quota`). Null for Plus members or older servers. */
data class ImageQuota(
    val limit: Int,
    val left: Int,
)

/** Local photo queued in a chat draft or outbox entry prior to upload/send. */
data class QueuedPicture(
    val file: String,
    val width: Int,
    val height: Int,
    val uploadId: String? = null,
)

/** Uploaded photo reference sent in `POST dms` / `POST groups/{id}/messages` / `PUT .../theme`. */
data class ChatPhotoUpload(
    val uploadId: String,
    val width: Int,
    val height: Int,
)

/** Server answer from `PUT dms/{user}/theme` or `PUT groups/{id}/theme`. */
data class ChatDress(
    val theme: String? = null,
    val background: ChatBackground? = null,
)

/** Unaccepted DM request totals (`GET dms?limit=1` -> `requests`). */
data class RequestCount(
    val count: Int = 0,
    val unread: Int = 0,
)

/** Embedded live preview of the story a chat message answered (`message.story`). */
data class ChatStoryCard(
    val id: String,
    val imageUrl: String? = null,
    val title: String? = null,
    val expiresAt: Instant,
)
