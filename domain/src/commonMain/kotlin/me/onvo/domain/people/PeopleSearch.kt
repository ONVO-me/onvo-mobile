package me.onvo.domain.people

/** The server answers with the newest accounts first, so the order is made here. */
object PeopleSearch {
    /** Longer texts are refused. */
    const val MAX_LENGTH = 50
    const val LIMIT = 50

    /** What is sent. The server finds nothing for a name with an "@". Empty means: do not ask. */
    fun query(text: String): String = text.trim().trimStart('@').take(MAX_LENGTH)

    /** Best match first. Inside a group the order of the server stays. */
    fun ranked(
        people: List<Author>,
        query: String,
        isFollowed: (Author) -> Boolean = { it.follow == FollowState.Following },
    ): List<Author> {
        val wanted = foldedForSearch(query(query))
        return people
            .filterNot(Author::isGuest)
            .sortedBy { rank(it, wanted, isFollowed) }
    }

    /** For a list that is on the device already. */
    fun filtered(
        people: List<Author>,
        text: String,
    ): List<Author> {
        val wanted = foldedForSearch(query(text))
        if (wanted.isEmpty()) return people
        return people.filter { wanted in foldedForSearch(it.username) || wanted in foldedForSearch(it.name) }
    }

    private fun rank(
        person: Author,
        wanted: String,
        isFollowed: (Author) -> Boolean,
    ): Int {
        val username = foldedForSearch(person.username)
        val name = foldedForSearch(person.name)
        return when {
            username == wanted -> 0
            username.startsWith(wanted) -> 1
            isFollowed(person) -> 2
            name.startsWith(wanted) -> 3
            name.split(SPACES).drop(1).any { it.startsWith(wanted) } -> 4
            else -> 5
        }
    }

    private val SPACES = Regex("\\s+")
}

/** Text as names are compared: "José" is found by "jose". */
fun foldedForSearch(text: String): String = stripAccents(text).lowercase()

internal expect fun stripAccents(text: String): String

/** People to follow, without the ones it makes no sense to offer. */
fun List<Author>.offered(
    me: String?,
    relationships: Relationships,
): List<Author> = filter {
    it.id != me && !it.isGuest && !relationships.isBlocked(it.id) && relationships.follow(it) == FollowState.None
}
