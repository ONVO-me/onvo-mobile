package me.onvo.domain.games

import kotlin.random.Random

/** What the API accepts, for counters and buttons in forms. Texts count with `String.length`. */
object GameLimits {
    // The Store page of a game
    const val title = 72
    const val description = 1000
    const val images = 8
    const val imageBytes = 6 * 1024 * 1024
    val imageTypes = listOf("image/jpeg", "image/png", "image/webp", "image/avif")
    val seats = 1..16

    /** A game with rooms needs somebody to play with. */
    val onlineCapacity = 2..16
    const val idLength = 63

    // Uploaded game files
    const val files = 2048
    const val filePath = 256
    const val gameBytes = 512L * 1024 * 1024

    // Community
    const val comment = 1000
    const val reportReason = 500
    val stars = 1..5
    const val search = 72

    // Rooms
    const val roomName = 48
    val roomCode = 4..32
    const val roomCountries = 249

    /** Games in one request, for cards and for the room directory. */
    const val directoryGames = 24

    // Agents
    const val agentLabel = 80
    const val agentConnections = 20
    val agentLifetime = 60..604_800

    /** Letters, digits, `_` and `-`. Capital letters count. */
    fun isRoomCode(code: String): Boolean =
        code.length in roomCode && code.all { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' || it == '-' || it == '_' }
}

/** Addresses of games and rooms inside ONVO. */
object GameID {
    private const val LINK_PREFIX = "link_"
    private const val LINK_DIGITS = 40
    private const val ROOM_DIGITS = 20
    private const val SLUG_LENGTH = 50

    /** Shared by its creator with a private link, not in the Store. */
    fun isLink(id: String): Boolean =
        id.length == LINK_PREFIX.length + LINK_DIGITS && id.startsWith(LINK_PREFIX) && id.drop(LINK_PREFIX.length).all(::isHex)

    fun isRoom(id: String): Boolean = id.length == ROOM_DIGITS && id.all(::isHex)

    fun isValid(id: String): Boolean = id.length in 1..GameLimits.idLength &&
        isLowerAlphanumeric(id.first()) &&
        id.all { isLowerAlphanumeric(it) || it == '-' || it == '_' }

    /**
     * For a new project only: the title may repeat, change later or have no Latin letters.
     */
    fun new(
        title: String,
        suffix: String = randomSuffix(),
    ): String {
        val slug = StringBuilder()
        for (char in title.lowercase().map(::withoutAccent)) {
            if (isLowerAlphanumeric(char)) {
                slug.append(char)
            } else if (slug.isNotEmpty() && slug.last() != '-') {
                slug.append('-')
            }
        }
        val short = slug.toString().take(SLUG_LENGTH).trimEnd('-')
        return short.ifEmpty { "game" } + "-" + suffix
    }

    fun randomSuffix(random: Random = Random.Default): String =
        random.nextBytes(6).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun withoutAccent(char: Char): Char = ACCENTS.indexOf(char).let { if (it < 0) char else PLAIN[it] }

    private const val ACCENTS = "àáâãäåāăąçćĉċčďèéêëēĕėęěĝğġģĥìíîïĩīĭįĵķĺļľñńņňòóôõöōŏőŕŗřśŝşšţťùúûüũūŭůűųŵýÿŷźżž"
    private const val PLAIN = "aaaaaaaaacccccdeeeeeeeeegggghiiiiiiiijklllnnnnoooooooorrrssssttuuuuuuuuuuwyyyzzz"

    private fun isHex(char: Char) = char in '0'..'9' || char in 'a'..'f'

    private fun isLowerAlphanumeric(char: Char) = char in '0'..'9' || char in 'a'..'z'
}
