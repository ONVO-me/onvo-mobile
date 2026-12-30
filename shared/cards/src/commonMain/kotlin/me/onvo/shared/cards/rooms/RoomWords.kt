package me.onvo.shared.cards.rooms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.AppLocale
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.games.GameAddress
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomMark
import me.onvo.shared.cards.game.GameWords

/** Words about rooms that need more than a key. */
object RoomWords {
    /** "5/8", in this order in both writing directions. */
    fun seats(room: Room): String = OnvoFormat.leftToRight("${room.occupied}/${room.capacity}")

    /** The flag of the host, the name in its own direction, and who may come in. */
    fun name(room: Room): String {
        val flag = room.creatorCountry?.let(::flag)
        // The first strong letter of the name decides its direction, not the language of the app.
        val name = "\u2068${room.name}\u2069"
        return GameWords.line(listOfNotNull(flag, name).joinToString(" "), flags(room.allowedCountries))
    }

    private fun flag(code: String): String? = OnvoCountry.byCode[code.uppercase()]?.flag

    private fun flags(codes: List<String>): String? {
        if (codes.isEmpty()) return null
        val shown = codes.take(SHOWN_FLAGS).mapNotNull(::flag).joinToString("")
        return if (codes.size > SHOWN_FLAGS) "$shown " + OnvoFormat.leftToRight("+${codes.size - SHOWN_FLAGS}") else shown
    }

    fun countries(
        codes: List<String>,
        language: String,
    ): String = codes.joinToString(if (AppLocale.usesArabicFont(language)) "، " else ", ") { OnvoCountry.name(it, language) }

    /** Everything a card shows, for TalkBack. */
    @Composable
    @ReadOnlyComposable
    fun spoken(
        item: RoomItem,
        isInside: Boolean,
    ): String {
        val room = item.room
        val language = LocalLanguage.current
        val state = if (isInside) "rooms.state.yours" else RoomMark.of(room)?.titleKey ?: "rooms.state.open"
        return listOfNotNull(
            tr(
                "rooms.a11y.card",
                "room" to room.name,
                "game" to GameWords.title(item.game),
                "state" to tr(state),
                "occupied" to room.occupied,
                "capacity" to room.capacity,
            ),
            room.creatorCountry?.let { tr("rooms.a11y.host", "country" to OnvoCountry.name(it, language)) },
            room.allowedCountries.takeIf { it.isNotEmpty() }?.let { tr("rooms.a11y.countries", "countries" to countries(it, language)) },
        ).joinToString(". ")
    }

    /** The address of a room. It never carries the code. */
    fun address(
        game: String,
        room: String,
        site: String = GameAddress.SITE,
    ): String = GameAddress.Room(game, room).url(site)

    private const val SHOWN_FLAGS = 3
}

val RoomMark.icon: OnvoIcon
    get() =
        when (this) {
            RoomMark.Locked -> OnvoIcon.Lock
            RoomMark.Full -> OnvoIcon.People
            RoomMark.Approval -> OnvoIcon.Hand
            RoomMark.Code -> OnvoIcon.Key
        }
