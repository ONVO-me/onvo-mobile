package me.onvo.domain.stories

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author

/** The stories of this session in the order of the server. */
data class StoryTray(
    val stories: ImmutableList<Story> = persistentListOf(),
    /** False until the first answer. */
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    /** The last attempt failed. Stories that are known stay. */
    val error: AppError? = null,
) {
    /**
     * The row of rings.
     *
     * @param me the own account id, null for a guest.
     * @param blocked people whose stories disappear at once, before the server is asked again.
     */
    fun rings(
        me: String?,
        blocked: Set<String> = emptySet(),
        now: Instant = Clock.System.now(),
    ): StoryRings {
        val people =
            stories
                .filter { !it.hasEnded(now) && it.user.id !in blocked }
                .groupBy { it.user.id }
                .values
                .map { StoryPerson(it.first().user, it.oldestFirst().toImmutableList()) }
        return StoryRings(
            own = people.firstOrNull { it.id == me },
            others = people.filter { it.id != me }.toImmutableList(),
        )
    }
}

/** One ring for each person. The own stories have their place at the beginning of the row. */
data class StoryRings(
    val own: StoryPerson? = null,
    val others: ImmutableList<StoryPerson> = persistentListOf(),
) {
    /** Everything that plays when this ring is tapped. The own stories play alone. */
    fun order(from: StoryPerson): List<String> =
        (if (from.id == own?.id) listOf(from) else others).flatMap { person -> person.stories.map(Story::id) }
}

/** The stories of one person that still run, the oldest first. Never empty. */
data class StoryPerson(
    val user: Author,
    val stories: ImmutableList<Story>,
) {
    val id: String get() = user.id
    val isSeen: Boolean get() = stories.all(Story::seen)

    /** Where watching goes on: after what was seen already. */
    val start: Story get() = stories.firstOrNull { !it.seen } ?: stories.first()

    /** The game that the mark on the ring stands for. */
    val game: GameRef? get() = start.anyGame ?: stories.firstNotNullOfOrNull(Story::anyGame)
}

/** Where a viewer begins, and what it plays. */
data class StoryOpening(
    val story: Story,
    val order: ImmutableList<String>,
)
