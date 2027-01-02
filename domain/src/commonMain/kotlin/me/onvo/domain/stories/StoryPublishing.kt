package me.onvo.domain.stories

import kotlinx.collections.immutable.ImmutableList
import me.onvo.domain.games.GameShare

/** A finished story on its way. */
data class StoryParcel(
    val content: Content,
    /** Null is one day. */
    val days: Int? = null,
    /** The current own story. Without a free place it has to go first, but only when the new one is up. */
    val replaces: String? = null,
) {
    sealed interface Content {
        data class Game(
            val share: GameShare,
            val caption: String? = null,
        ) : Content

        /** In the order they play. Several go live together or not at all. */
        data class Pictures(
            val frames: ImmutableList<StoryFrame>,
        ) : Content

        data class Video(
            val clip: StoryClip,
        ) : Content
    }

    companion object {
        /** The server limit for one caption, in UTF-16 units. */
        const val MAX_CAPTION = 300

        /** Several stories at once need a membership. */
        const val MOST_PICTURES = 20
    }
}

/** Outcome of uploading a story video, its poster, and optional overlay. */
sealed interface StoryClipUploadResult {
    data class Success(
        val share: VideoShare,
    ) : StoryClipUploadResult

    data class Failed(
        val problem: StoryProblem,
    ) : StoryClipUploadResult
}

/** A video that uploads itself when its turn comes to go live. */
class StoryClip(
    /** Two clips with the same id upload once and reuse the receipt on retry. */
    val id: String,
    val caption: String? = null,
    val upload: suspend (onProgress: (Float) -> Unit) -> StoryClipUploadResult,
)

/** A photo or a background that is drawn when its turn comes to go up. */
class StoryFrame(
    /** Two frames with the same id look the same. What went up once is used again. */
    val id: String,
    val caption: String? = null,
    /** The encoded picture. Null when the photo can not be read. */
    val picture: suspend () -> ByteArray?,
)

/** How far the own story is. The own ring draws it. */
sealed interface StoryPublishing {
    data object Idle : StoryPublishing

    data class Uploading(
        /** From 0 to 1, all pictures together. */
        val share: Float,
        val done: Int,
        val total: Int,
    ) : StoryPublishing

    data object Sharing : StoryPublishing
}

sealed interface StoryPublishResult {
    data class Published(
        val ids: ImmutableList<String>,
    ) : StoryPublishResult

    data class Failed(
        val problem: StoryProblem,
    ) : StoryPublishResult

    /** The one before is still on its way. The second tap means the same story. */
    data object Busy : StoryPublishResult
}

/** Why a story was not published, as far as it matters for what to do next. */
sealed interface StoryProblem {
    data object UploadFailed : StoryProblem

    data object VideoUploadFailed : StoryProblem

    data object VideoTooLarge : StoryProblem

    data object VideoUnreadable : StoryProblem

    /** All storage for pictures is used. */
    data object StorageFull : StoryProblem

    /** No uploads left this month. */
    data object MonthlyFull : StoryProblem

    /** One of several, counted from zero. The others that went up are kept. */
    data class PhotoFailed(
        val index: Int,
    ) : StoryProblem

    /** No free place for another own story. */
    data object Limit : StoryProblem

    /** There are places, but not for all of them. */
    data class TooMany(
        val free: Int,
    ) : StoryProblem

    /** The plan ended since the composer read it. */
    data object NeedsPlan : StoryProblem

    data object RoomGone : StoryProblem

    data object RoomClosed : StoryProblem

    data object GameGone : StoryProblem

    /** The game can not be played together, so there is nothing to invite to. */
    data object SoloOnly : StoryProblem

    /** The server can not open or read rooms at the moment. */
    data object RoomsDown : StoryProblem

    data object TooFast : StoryProblem

    data object Offline : StoryProblem

    data object Other : StoryProblem

    /** The card has to be chosen again. Everything else can be sent once more as it is. */
    val needsOtherGame: Boolean
        get() = this == RoomGone || this == RoomClosed || this == GameGone || this == SoloOnly
}

/** How many own stories may run at once, and what that means for a new one. */
data class StoryPlaces(
    val live: Int,
    /** Null on servers that give everybody one story a day. */
    val limit: Int?,
    /** How many days a story of this plan can run. */
    val days: Int? = null,
) {
    private val most: Int get() = maxOf(1, limit ?: 1)
    val isFull: Boolean get() = live >= most

    /** With a single place the new story can take it. Nobody can guess which one of several has to go. */
    val replaces: Boolean get() = isFull && most == 1
    val hasSeveral: Boolean get() = most > 1

    /** How many can be shared now, in one go. */
    val free: Int get() = if (replaces) 1 else (most - live).coerceIn(0, StoryParcel.MOST_PICTURES)
}
