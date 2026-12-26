package me.onvo.domain.build

import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameRef

/**
 * An idea that turns into a brief for whoever writes the game. It is made and kept on this phone.
 * ONVO writes no game by itself.
 */
data class GamePlan(
    val idea: String = "",
    /** A Store game to start from. It is only an address in the brief: nothing is copied. */
    val reference: Reference? = null,
    val hasPicture: Boolean = false,
    val answers: Map<Topic, String> = emptyMap(),
    /** Questions that were seen, answered or not. */
    val seen: Set<Topic> = emptySet(),
    val saves: Saves? = null,
    val title: String = "",
    val category: GameCategory = GameCategory.Adventure,
    val capacity: Int = 8,
    val guests: Boolean = true,
    /** Chosen once, when an agent or the server hears of the game for the first time. See [claimed]. */
    val gameId: String? = null,
    /** The ID belongs to a project now. */
    val hasProject: Boolean = false,
) {
    enum class Topic(
        val wire: String,
    ) {
        Goal("goal"),
        Controls("controls"),
        Style("style"),
        Progress("progress"),
    }

    /** What players keep between games. */
    enum class Saves(
        val wire: String,
    ) {
        Fresh("fresh"),
        Cloud("cloud"),
    }

    data class Reference(
        val id: String,
        val title: String? = null,
        val cover: String? = null,
        val creator: String? = null,
    ) {
        constructor(game: GameRef) : this(game.id, game.title, game.image, game.creator)
    }

    operator fun get(topic: Topic): String = answers[topic].orEmpty()

    fun with(
        topic: Topic,
        answer: String,
    ): GamePlan = copy(answers = if (answer.isEmpty()) answers - topic else answers + (topic to answer))

    fun seeing(topic: Topic): GamePlan = copy(seen = seen + topic)

    fun claimed(): GamePlan = if (gameId != null) this else copy(gameId = GameID.new(title))

    /** Beyond the idea, so there is something to go on with. */
    val isStarted: Boolean get() = seen.isNotEmpty() || hasProject
    val isEmpty: Boolean get() = this == GamePlan()

    /** There is something to plan with. */
    val hasIdea: Boolean get() = idea.isNotBlank() || reference != null

    /** Words around the answers, in the language of the app. */
    data class Words(
        val topics: Map<Topic, String>,
        val fresh: String,
        val saved: String,
        val capacity: String,
        val guests: String,
        val account: String,
    )

    /** The finished text. Parts without an answer are left out. */
    fun brief(words: Words): String {
        val parts =
            buildList {
                add(title)
                add(reference?.let { "ONVO · /games/${it.id}" }.orEmpty())
                add(idea)
                when (saves) {
                    Saves.Fresh -> add(words.fresh)
                    Saves.Cloud -> add(words.saved)
                    null -> Unit
                }
                for (topic in Topic.entries) {
                    // The answer stays in the plan when somebody chooses a fresh start, and comes back
                    // with the other choice.
                    if (topic == Topic.Progress && saves == Saves.Fresh) continue
                    val answer = this@GamePlan[topic].trim()
                    if (answer.isNotEmpty()) add((words.topics[topic] ?: topic.wire) + "\n" + answer)
                }
                add("${words.capacity} · $capacity")
                add(if (guests) words.guests else words.account)
            }
        return parts.map(String::trim).filter(String::isNotEmpty).joinToString("\n\n")
    }

    /** The draft that a project starts with. */
    fun listing(
        untitled: String,
        language: String,
    ): GameManifest = GameManifest(
        title = title.trimmedTo(GameLimits.title).ifEmpty { untitled },
        description = idea.trimmedTo(GameLimits.description),
        category = category,
        online = capacity > 1,
        capacity = capacity,
        guests = guests,
        defaultLocale = language,
        languages = emptyList<String>().toImmutableList(),
    )

    companion object {
        const val IDEA_LIMIT = 1000
        const val ANSWER_LIMIT = 360
        val players = 1..16
    }
}

/** At most [limit] long, never cut in the middle of a character, without outer spaces. */
internal fun String.trimmedTo(limit: Int): String {
    val text = trim()
    if (text.length <= limit) return text
    val end = if (text[limit - 1].isHighSurrogate()) limit - 1 else limit
    return text.take(end).trim()
}
