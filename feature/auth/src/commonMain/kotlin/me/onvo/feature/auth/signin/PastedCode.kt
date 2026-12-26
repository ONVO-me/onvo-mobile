package me.onvo.feature.auth.signin

import me.onvo.domain.account.AuthRules
import me.onvo.domain.account.RecoveryCode

/** Finds a code in what somebody copied from a mail: the code alone, or the sentence around it. */
object PastedCode {
    private val registration = Regex("""(?<!\d)\d{3}[\s-]?\d{3}(?!\d)""")
    private val recovery = Regex("""(?<![A-Za-z0-9])[A-Z0-9]{4}[\s-]?[A-Z0-9]{4}(?![A-Za-z0-9])""")

    /** The six digits for a new account. */
    fun registration(text: String): String? =
        registration.find(text.withLatinDigits())?.value?.filter(Char::isDigit)?.takeIf { it.length == AuthRules.CODE_LENGTH }

    /** The eight characters for a new password. Small letters only count when there is nothing else. */
    fun recovery(text: String): String? {
        val latin = text.withLatinDigits()
        val found = recovery.find(latin) ?: recovery.matchEntire(latin.trim().uppercase()).takeIf { latin.any(Char::isDigit) }
        return found?.let { RecoveryCode.clean(it.value) }?.takeIf { it.length == RecoveryCode.LENGTH }
    }

    private fun String.withLatinDigits() = map { if (it.isDigit()) it.digitToInt().digitToChar() else it }.joinToString("")
}
