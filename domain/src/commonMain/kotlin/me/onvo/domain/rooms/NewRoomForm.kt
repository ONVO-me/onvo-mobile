package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.text.cutTo
import me.onvo.core.text.fits
import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits
import me.onvo.domain.play.RoomNickname
import me.onvo.domain.play.RoomOptions

/**
 * The form for a new room, with the rules of its game. Nothing in here is refused by the service
 * later. Name, seats, code, guests and identity cannot be changed after the room is open.
 */
data class NewRoomForm(
    val title: String,
    val isLink: Boolean,
    /** How many seats the game allows. */
    val seatRange: IntRange,
    val gameAllowsGuests: Boolean,
    val name: String,
    val seats: Int = seatRange.last,
    val visibility: Visibility = Visibility.Link,
    val code: String = "",
    val approval: Boolean = false,
    val guests: Boolean = true,
    /** Everyone can join when it is empty. */
    val countries: ImmutableList<String> = persistentListOf(),
    val anonymous: Boolean = false,
    /** What a hidden host is called in the room. Empty leaves the name to the service. */
    val nickname: String = "",
    val chat: Boolean = true,
    val voice: Boolean = true,
    /** People in the room can write to each other alone. */
    val direct: Boolean = true,
) {
    enum class Visibility { Link, Listed, Code }

    val hasName: Boolean get() = name.fits(GameLimits.roomName)
    val hasCode: Boolean get() = visibility != Visibility.Code || GameLimits.isRoomCode(code.trim())
    val hasNickname: Boolean get() = !anonymous || nickname.isBlank() || RoomNickname.cleaned(nickname) != null
    val isReady: Boolean get() = hasName && hasCode && hasNickname

    /** Typing stops at the limit of the service. */
    fun rename(text: String): NewRoomForm = copy(name = text.cutTo(GameLimits.roomName))

    fun toggleCountry(country: String): NewRoomForm = when {
        country in countries -> copy(countries = (countries - country).toImmutableList())
        countries.size < GameLimits.roomCountries -> copy(countries = (countries + country).toImmutableList())
        else -> this
    }

    /** The same form for another game. Choices stay, what depended on the last game does not. */
    fun movedTo(game: Game): NewRoomForm {
        val next = of(game)
        val hasOwnName = name != title.trimmedTo(GameLimits.roomName)
        return next.copy(
            name = if (hasOwnName) name else next.name,
            visibility =
                when {
                    visibility == Visibility.Code -> Visibility.Code
                    next.isLink || isLink -> next.visibility
                    else -> visibility
                },
            code = code,
            approval = approval,
            countries = countries,
            anonymous = anonymous,
            nickname = nickname,
            guests = guests,
            chat = chat,
            voice = voice,
            direct = direct,
        )
    }

    /** @param voiceIncluded null when nobody knows the plan. The service decides then. */
    fun options(voiceIncluded: Boolean?): RoomOptions = RoomOptions(
        name = name.trimmedTo(GameLimits.roomName),
        capacity = seats,
        listed = visibility == Visibility.Listed,
        requiresApproval = approval,
        code = if (visibility == Visibility.Code) code.trim() else null,
        allowGuests = gameAllowsGuests && guests,
        allowedCountries = countries,
        anonymous = anonymous,
        guestName = if (anonymous) RoomNickname.cleaned(nickname) else null,
        chat = chat,
        voice = if (voiceIncluded == true) voice else null,
        direct = direct,
    )

    fun titleKey(visibility: Visibility): String = when (visibility) {
        Visibility.Link -> "rooms.setup.link"
        Visibility.Listed -> if (isLink) "rooms.setup.gamePage" else "rooms.setup.public"
        Visibility.Code -> "rooms.setup.code"
    }

    fun hintKey(visibility: Visibility): String = titleKey(visibility) + ".hint"

    companion object {
        /** @param needsPublicRoom for a room that goes onto an invitation. */
        fun of(
            game: Game,
            needsPublicRoom: Boolean = false,
        ): NewRoomForm {
            val most = game.capacity.coerceAtLeast(1)
            return NewRoomForm(
                title = game.title,
                isLink = game.isLink,
                // The service refuses rooms that are too small to start the game.
                seatRange = minOf(most, maxOf(2, game.minPlayers))..most,
                gameAllowsGuests = game.allowsGuests,
                name = game.title.trimmedTo(GameLimits.roomName),
                // A link game is in no list. Its page is only seen by people who have the link.
                visibility = if (game.isLink || needsPublicRoom) Visibility.Listed else Visibility.Link,
            )
        }
    }
}
