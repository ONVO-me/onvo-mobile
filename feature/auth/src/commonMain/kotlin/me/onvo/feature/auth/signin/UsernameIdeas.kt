package me.onvo.feature.auth.signin

import me.onvo.domain.account.AuthRules

/** Names to tap, made from what somebody already told us. Whether they are free is checked when one is tapped. */
object UsernameIdeas {
    private const val LIMIT = 30
    private const val COUNT = 3

    /** Before anything was typed. */
    fun first(
        email: String,
        name: String = "",
    ): List<String> {
        val bases = listOf(plain(name), plain(email.substringBefore('@')), plain(email.substringBefore('@').substringBefore('+')))
        return bases.filter(AuthRules::isUsername).distinct().take(COUNT)
    }

    /** After [wanted] turned out to be taken. The same name gives the same ideas. */
    fun instead(wanted: String): List<String> {
        val base = plain(wanted).trimEnd { it.isDigit() || it == '_' }.ifEmpty { plain(wanted) }
        if (base.isEmpty()) return emptyList()
        val number = 10 + base.fold(7) { sum, letter -> (sum * 31 + letter.code) and 0xffff } % 89
        return listOf(fit(base, "_plays"), fit(base, number.toString()), "its_" + base.take(LIMIT - 4), fit(base, "_gg"))
            .filter { AuthRules.isUsername(it) && it != wanted }
            .distinct()
            .take(COUNT)
    }

    private fun fit(base: String, end: String) = base.take(LIMIT - end.length) + end

    /** Only what a username may contain. Everything else becomes one underscore. */
    private fun plain(text: String): String =
        text.trim().lowercase()
            .map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }
            .joinToString("")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(LIMIT)
}
