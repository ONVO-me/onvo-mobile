package me.onvo.feature.rooms.parts

import kotlin.time.Duration.Companion.seconds
import me.onvo.core.text.Strings
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomItem

/** Words about rooms that only the sheets of rooms need. */
object RoomText {
    /** The name in its own direction. Its first strong letter decides, not the language of the app. */
    fun isolated(name: String): String = "\u2068$name\u2069"

    /** The time a room may last, such as "2 hours" or "1 hour 30 minutes". */
    fun lifetime(
        length: Int,
        language: String,
    ): String = length.seconds.toComponents { hours, minutes, _, _ ->
        listOfNotNull(
            hours.toInt().takeIf { it > 0 }?.let { Strings.plural("rooms.time.hours", it, language) },
            minutes.takeIf { it > 0 || hours == 0L }?.let { Strings.plural("rooms.time.minutes", it, language) },
        ).joinToString(" ")
    }
}

/** A room of which only the address is known, for its link and its game. */
fun unknownRoom(
    game: Game,
    id: String,
) = RoomItem(game, Room(id, name = "", capacity = 0, occupied = 0, playing = 0))
