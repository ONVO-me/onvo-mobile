package me.onvo.domain.account

import kotlin.time.Instant

/**
 * What can be checked on the device, so that a typing mistake does not use up one of the few
 * requests the server allows per minute.
 */
object AuthRules {
    const val NAME_LIMIT = 60
    const val MINIMUM_PASSWORD = 8
    const val CODE_LENGTH = 6

    /** Between two mails with the same code. */
    const val RESEND_SECONDS = 60

    /** The server drops a registration with the fifth wrong code, but only tells with the sixth. */
    const val CODE_ATTEMPTS = 5

    private val username = Regex("(?=[0-9_]*[A-Za-z])[A-Za-z0-9_]{2,30}")
    private val email = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")

    fun isUsername(text: String): Boolean = username.matches(text)

    fun isEmail(text: String): Boolean = text.length <= 254 && email.matches(text)

    fun isNewPassword(text: String): Boolean = text.length >= MINIMUM_PASSWORD

    fun isName(text: String): Boolean = text.trim().length <= NAME_LIMIT

    /** Null for an empty name, because the server refuses one. */
    fun name(raw: String): String? = raw.trim().ifEmpty { null }

    /**
     * A username, a mail address or a phone number the way the server knows it: without outer
     * space, without the @ of a handle, and a phone number without its spaces.
     */
    fun identifier(raw: String): String {
        val text = raw.trim()
        return phone(text) ?: text.removePrefix("@")
    }

    /** Null when there is anything in it that no phone number has. */
    fun phone(text: String): String? {
        val number = StringBuilder()
        for (character in text) {
            when {
                character in " -.()\u00A0" -> Unit
                character == '+' && number.isEmpty() -> number.append('+')
                character.isDigit() -> number.append(character.digitToInt())
                else -> return null
            }
        }
        return number.toString().takeIf { it.count(Char::isDigit) in 6..20 }
    }

    /** "29:05", for the time a code still works. */
    fun clock(seconds: Int): String {
        val left = seconds.coerceAtLeast(0)
        return "${left / 60}:${(left % 60).toString().padStart(2, '0')}"
    }

    fun secondsLeft(
        until: Instant,
        now: Instant,
    ): Int = ((until - now).inWholeMilliseconds.coerceAtLeast(0) + 999).div(1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/**
 * The code in a mail about a forgotten password. It has eight characters that cannot be mistaken
 * for each other, so there is no I, L, O, 0 or 1.
 */
object RecoveryCode {
    const val LENGTH = 8
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun clean(text: String): String = text
        // Arabic keyboards type their own digits.
        .map { if (it.isDigit()) it.digitToInt().digitToChar() else it.uppercaseChar() }
        .filter { it in ALPHABET }
        .take(LENGTH)
        .joinToString("")

    /** In two halves, which is how people read it. Only for the screen. */
    fun grouped(code: String): String {
        val clean = clean(code)
        return if (clean.length > LENGTH / 2) clean.take(LENGTH / 2) + " " + clean.drop(LENGTH / 2) else clean
    }
}
