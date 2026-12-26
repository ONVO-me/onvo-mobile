package me.onvo.play.room

/** The spelling rules the play service checks. Asking first gives an error instead of a closed socket. */
object RoomRules {
    const val maxCommandBytes = 16 * 1024
    const val maxSignalBytes = 2048

    /** `/^[a-zA-Z][a-zA-Z0-9_.:-]{0,63}$/` */
    fun isEventName(name: String): Boolean =
        name.length in 1..64 && isLetter(name[0]) && name.all { isAlphanumeric(it) || it == '_' || it == '.' || it == ':' || it == '-' }

    /** `/^[a-f0-9]{20}$/`, a seat, scope or room issued by the service. */
    fun isSeat(id: String): Boolean = id.length == 20 && id.all { it in '0'..'9' || it in 'a'..'f' }

    /** `/^[a-zA-Z0-9_-]{1,64}$/` */
    fun isRoomID(id: String): Boolean = id.length in 1..64 && id.all { isAlphanumeric(it) || it == '_' || it == '-' }

    /** `/^[a-z0-9_-]{1,64}$/` */
    fun isGameID(id: String): Boolean = isRoomID(id) && id.none { it in 'A'..'Z' }

    /** `/^[a-z][a-z0-9_-]{0,31}$/` */
    fun isCollection(name: String): Boolean = isGameID(name) && name.length <= 32 && name[0] in 'a'..'z'

    /** ASCII letters and digits only. */
    fun isAlphanumeric(char: Char): Boolean = isLetter(char) || char in '0'..'9'

    private fun isLetter(char: Char): Boolean = char in 'a'..'z' || char in 'A'..'Z'
}
