package me.onvo.domain.account

/** Which countries can write to this account. */
data class CountryRule(
    val mode: Mode,
    /** ISO codes of two letters. Only [Mode.Allow] and [Mode.Block] use them. */
    val countries: List<String> = emptyList(),
) {
    enum class Mode(
        val wire: String,
    ) {
        All("all"),
        Same("same"),
        Allow("allow"),
        Block("block"),
        None("none"),
        ;

        val usesList: Boolean get() = this == Allow || this == Block

        companion object {
            fun of(wire: String?): Mode? = entries.firstOrNull { it.wire == wire }
        }
    }

    /** Direct messages and questions have a rule each. */
    enum class Channel(
        val wire: String,
    ) : PreferenceField {
        Direct("dm_countries"),
        Questions("question_countries"),
    }

    /** A list that is still empty stays on the screen and is not saved. */
    val isValid: Boolean get() = !mode.usesList || countries.isNotEmpty()

    /** The server refuses duplicates, and a list where the mode has no use for one. */
    val cleaned: CountryRule
        get() = CountryRule(mode, if (mode.usesList) countries.map { it.uppercase() }.distinct().sorted() else emptyList())

    companion object {
        val Everyone = CountryRule(Mode.All)
        const val MAX_COUNTRIES = 249
    }
}
