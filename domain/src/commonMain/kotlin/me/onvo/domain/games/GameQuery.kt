package me.onvo.domain.games

/** What the Store and the shelves can filter by. */
data class GameQuery(
    val text: String = "",
    val category: GameCategory? = null,
    val mode: Mode = Mode.All,
    val sort: Sort = Sort.Standard,
    /** A username. */
    val creator: String? = null,
) {
    enum class Mode { All, Online, Solo, Interactive }

    /** [Standard] is newest in the Store, and last saved or last played on a shelf. */
    enum class Sort { Standard, Popular, Rating }

    /** The filter sheet has something to reset. Text and category have controls of their own. */
    val isFiltered: Boolean get() = mode != Mode.All || sort != Sort.Standard

    companion object {
        const val PAGE_SIZE = 24
    }
}
