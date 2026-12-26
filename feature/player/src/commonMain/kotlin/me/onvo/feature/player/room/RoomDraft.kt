package me.onvo.feature.player.room

import kotlin.random.Random
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.format.clippedTo
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomOptions

/** The form for a new room. Name, seats, code, guests and identity cannot be changed later. */
data class RoomDraft(
    val limits: Limits,
    val isAnonymous: Boolean = false,
    /** Only for a player who hides the account. */
    val nickname: String? = null,
    val visibility: Visibility = Visibility.Link,
    val code: String = "",
    val approval: Boolean = false,
    val name: String = "",
    val seats: Int = limits.seats.last,
    val countries: ImmutableList<String> = persistentListOf(),
    val guests: Boolean = true,
    val chat: Boolean = true,
    val voice: Boolean = true,
    val direct: Boolean = true,
) {
    enum class Visibility { Link, Listed, Code }

    /** Who may be in the room and what the game allows. */
    data class Limits(
        val title: String,
        val seats: IntRange,
        val allowsGuests: Boolean,
    ) {
        constructor(title: String, capacity: Int, minPlayers: Int, allowsGuests: Boolean) : this(
            title = title,
            // The service refuses rooms that are too small to start the game.
            seats = minOf(maxOf(1, capacity), maxOf(2, minPlayers))..maxOf(1, capacity),
            allowsGuests = allowsGuests,
        )
    }

    val isCodeValid: Boolean get() = visibility != Visibility.Code || RoomCode.isValid(code.trim())

    /**
     * @param voiceIncluded null when the plan is unknown. The service decides then.
     * @param suffix tells rooms without a name of their own apart, four hex digits.
     */
    fun options(
        voiceIncluded: Boolean?,
        suffix: String,
    ): RoomOptions {
        val typed = name.trim()
        return RoomOptions(
            anonymous = if (isAnonymous) true else null,
            guestName = if (isAnonymous) nickname else null,
            allowGuests = if (limits.allowsGuests) guests else null,
            allowedCountries = countries.ifEmpty { null },
            name = if (typed.isEmpty()) "${limits.title.clippedTo(40)} · $suffix" else typed.clippedTo(MAX_NAME),
            capacity = seats,
            listed = visibility == Visibility.Listed,
            requiresApproval = approval,
            code = if (visibility == Visibility.Code) code.trim() else null,
            chat = chat,
            voice = if (voiceIncluded == true) voice else null,
            channels = RoomChannels(direct = direct),
        )
    }

    companion object {
        const val MAX_NAME = 48

        fun randomSuffix(random: Random = Random): String = random
            .nextInt(0x10000)
            .toString(16)
            .uppercase()
            .padStart(4, '0')
    }
}

/**
 * Changes to the channels of a room. The service always takes the whole set, so every change
 * starts from the newest room.
 */
sealed interface ChannelEdit {
    data class Chat(
        val chat: RoomChannels.Chat,
    ) : ChannelEdit

    data class Voice(
        val voice: RoomChannels.Voice,
    ) : ChannelEdit

    data class Direct(
        val isOn: Boolean,
    ) : ChannelEdit

    data class Add(
        val id: String,
        val label: String,
    ) : ChannelEdit

    data class Remove(
        val id: String,
    ) : ChannelEdit

    /** Null turns the distance effect off. */
    data class Range(
        val range: Double?,
    ) : ChannelEdit

    fun applied(channels: RoomChannels): RoomChannels = when (this) {
        is Chat -> channels.copy(chat = chat)
        is Voice -> channels.copy(voice = voice)
        is Direct -> channels.copy(direct = isOn)
        is Add -> {
            val label = label.trim().clippedTo(MAX_LABEL)
            if (label.isEmpty() || channels.groups.size >= MAX_GROUPS) {
                channels
            } else {
                channels.copy(groups = channels.groups + RoomGroup(id, label))
            }
        }
        is Remove -> channels.copy(groups = channels.groups.filter { it.id != id })
        is Range -> channels.copy(range = range?.coerceIn(1.0, 1_000_000.0))
    }

    companion object {
        const val MAX_GROUPS = 16
        const val MAX_LABEL = 32

        /** Without a room-wide conversation there are no private ones, whatever was chosen before. */
        fun allowsDirect(channels: RoomChannels): Boolean = channels.direct && channels.chat != RoomChannels.Chat.Group

        /** The number pad types the digits of the phone's language. Null when nothing was typed. */
        fun range(typed: String): Double? = typed
            .filter { it.isDigit() }
            .map { it.digitToInt() }
            .joinToString("")
            .toDoubleOrNull()

        fun newGroupId(random: Random = Random): String {
            val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
            return "g" + (1..12).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
        }
    }
}
