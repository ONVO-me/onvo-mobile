package me.onvo.domain.play

import me.onvo.core.text.categoryOf
import me.onvo.core.text.codePointSequence
import me.onvo.core.text.composed

/**
 * A name for one room, for guests and for people who hide their account. The rules are those of the
 * service, so that a mistake shows before anything is sent.
 */
object RoomNickname {
    /** Counted as the service does, in UTF-16. */
    const val MAX_LENGTH = 24

    /** The name as the service keeps it, or null when it would be refused. */
    fun cleaned(text: String): String? {
        if (text.codePointSequence().any(::isForbidden)) return null
        val name = text.composed().trim().replace(Spaces, " ")
        return name.takeIf { it.length <= MAX_LENGTH && it.codePointSequence().any(::isVisible) }
    }

    private fun isForbidden(codePoint: Int): Boolean = when (categoryOf(codePoint)) {
        CharCategory.CONTROL,
        CharCategory.FORMAT,
        CharCategory.SURROGATE,
        CharCategory.LINE_SEPARATOR,
        CharCategory.PARAGRAPH_SEPARATOR,
        -> true

        // An address could be taken for an account.
        else -> codePoint == '@'.code
    }

    /** A letter, a digit or a picture. */
    private fun isVisible(codePoint: Int): Boolean = when (categoryOf(codePoint)) {
        CharCategory.UPPERCASE_LETTER,
        CharCategory.LOWERCASE_LETTER,
        CharCategory.TITLECASE_LETTER,
        CharCategory.MODIFIER_LETTER,
        CharCategory.OTHER_LETTER,
        CharCategory.DECIMAL_DIGIT_NUMBER,
        CharCategory.LETTER_NUMBER,
        CharCategory.OTHER_NUMBER,
        CharCategory.OTHER_SYMBOL,
        -> true

        else -> false
    }

    private val Spaces = Regex(" +")
}
