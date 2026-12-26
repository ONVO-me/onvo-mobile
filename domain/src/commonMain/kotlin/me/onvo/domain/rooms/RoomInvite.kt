package me.onvo.domain.rooms

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind

/** Where an invitation was posted. Only the first message of a post and a story can hold one. */
sealed interface InviteSource {
    val id: String

    data class Message(
        override val id: String,
    ) : InviteSource

    data class Story(
        override val id: String,
    ) : InviteSource
}

/**
 * How an invitation stands right now. In a post it ends after a day, and everywhere when the game
 * gets a new release.
 */
data class RoomInvite(
    /** The viewer said they want to play. */
    val interested: Boolean,
    val count: Int,
    /** The viewer sent the invitation. */
    val owner: Boolean,
    /** False when it has a room that nobody can enter: locked, full, private or gone. */
    val available: Boolean,
    /** A public room with a free seat. */
    val roomId: String? = null,
) {
    /** Nobody opened a room yet, so people can say that they want to play. */
    val collectsInterest: Boolean get() = available && roomId == null

    fun withInterest(isOn: Boolean): RoomInvite =
        if (isOn == interested) this else copy(interested = isOn, count = (count + if (isOn) 1 else -1).coerceAtLeast(0))

    companion object {
        val LIFETIME = 24.hours
    }
}

/** What this person did to an invitation of their own. Lists still hold the old card. */
sealed interface InviteChange {
    data class OpenedRoom(
        val room: String,
    ) : InviteChange

    data object Cancelled : InviteChange

    fun applyTo(ref: GameRef): GameRef = when (this) {
        Cancelled -> ref.copy(kind = GameShareKind.Game, room = null)
        is OpenedRoom -> ref.copy(kind = GameShareKind.Room, room = room)
    }
}

/** What became of "I'm in". */
enum class InviteAnswer {
    Accepted,

    /** The invitation ended, or it has a room by now. */
    Over,
    Failed,
}

/** What became of giving an invitation its room, or of taking the invitation back. */
enum class AttachResult {
    Done,

    /** Private, locked, full or closed. Another room can still work. */
    RoomClosed,

    /** The game has a new release, or the invitation is over. Only a new one helps. */
    Outdated,
    Failed,
}

/**
 * An invitation this person answered with "I'm in". Enough to tell them later that the room is
 * open, without asking for the notifications, which would mark those as seen.
 */
data class AnsweredInvite(
    val source: InviteSource,
    val game: String,
    val title: String,
    val host: Host? = null,
    val ends: Instant,
) {
    data class Host(
        val name: String,
        val avatar: String? = null,
    )

    companion object {
        /** Nothing holds an invitation for longer than a day. */
        fun of(
            source: InviteSource,
            game: String,
            title: String,
            now: Instant,
            host: Host? = null,
            postedAt: Instant? = null,
        ): AnsweredInvite = AnsweredInvite(source, game, title, host, minOf(postedAt ?: now, now) + RoomInvite.LIFETIME)
    }
}

/** A room that somebody was waiting for. */
data class OpenedInvite(
    val invite: AnsweredInvite,
    val room: String,
)
