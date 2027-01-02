package me.onvo.domain.notifications

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.people.Author

/** One row of the notification list. The server groups events of one kind about one thing. */
data class AppNotification(
    val id: String,
    val kind: Kind,
    val state: State = State.Unread,
    /** Three people at most, newest first. Empty for a guest or a hidden person. */
    val actors: ImmutableList<Author> = persistentListOf(),
    /** Counts events, not people: three replies of one person count as three. */
    val actorCount: Int = 1,
    val isGuest: Boolean = false,
    /** Null when the content was deleted, has ended or is closed to the viewer. */
    val destination: Destination? = null,
    /** The post, message or story this is about. Takes the "mute this" action. */
    val targetId: String? = null,
    /** The start of the text it is about. */
    val preview: String? = null,
    /** A picture of the post it is about. */
    val targetMediaUrl: String? = null,
    /** The list is sorted by this time. A grouped row moves up with each event. */
    val createdAt: Instant = Instant.DISTANT_PAST,
) {
    enum class Kind {
        Question,
        Reply,
        Answer,
        Like,
        Follow,
        Repost,
        StoryLike,
        StoryView,
        StoryComment,
        GameComment,
        GameResponse,
        RoomReady,
        PlusGift,
        CrewInvite,
        CrewJoined,
    }

    /** Where a tap leads. The server works it out for this viewer on every read. */
    sealed interface Destination {
        data class Post(
            val id: String,
            val message: String? = null,
        ) : Destination

        data class Profile(
            val username: String,
        ) : Destination

        data class Story(
            val id: String,
        ) : Destination

        data class Question(
            val id: String,
        ) : Destination

        data class Gift(
            val order: String,
            val months: Int,
        ) : Destination

        data class Game(
            val id: String,
            val comment: String,
        ) : Destination

        data class Link(
            val game: String,
            val id: String,
            val title: String,
        ) : Destination
    }

    enum class State { Unread, Seen, Read }

    /** Who did it, without inventing people. */
    sealed interface Who {
        data object Guest : Who

        data object Someone : Who

        data class One(
            val name: String,
        ) : Who

        data class Two(
            val first: String,
            val second: String,
        ) : Who

        /** Three people or more, and nobody knows how many. */
        data class Several(
            val first: String,
            val second: String,
        ) : Who

        data class Many(
            val first: String,
            val others: Int,
        ) : Who
    }

    val who: Who
        get() {
            val names = actors.map(Author::name).filter(String::isNotEmpty)
            val first = names.firstOrNull() ?: return if (isGuest) Who.Guest else Who.Someone
            return when (kind) {
                Kind.Like, Kind.Follow, Kind.StoryLike, Kind.StoryView -> {
                    val people = maxOf(actorCount, names.size)
                    when {
                        people == 1 -> Who.One(first)
                        people == 2 && names.size == 2 -> Who.Two(first, names[1])
                        else -> Who.Many(first, people - 1)
                    }
                }

                // One person can do these again and again. The server keeps three different people,
                // so fewer than three names is everybody.
                else ->
                    when (names.size) {
                        1 -> Who.One(first)
                        2 -> Who.Two(first, names[1])
                        else -> Who.Several(first, names[1])
                    }
            }
        }

    /** The one person behind it, who can be blocked from here. */
    val onlyPerson: Author? get() = actors.singleOrNull()?.takeIf { who is Who.One && !it.isGuest }

    /** The post whose notifications can be muted. */
    val mutablePost: String? get() = targetId.takeIf { destination is Destination.Post }
}

/** The chips above the list are [chips]. */
enum class NotificationFilter(
    val wire: String?,
) {
    All(null),
    Engaged("engaged"),
    Updates("updates"),
    Replies("replies"),
    Likes("likes"),
    Follows("follows"),
    Games("games"),
    ;

    companion object {
        val chips = listOf(All, Games, Replies, Likes, Follows)
    }
}
