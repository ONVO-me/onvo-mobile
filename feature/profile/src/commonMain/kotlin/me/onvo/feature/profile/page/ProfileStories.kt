package me.onvo.feature.profile.page

import kotlin.time.Instant
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.oldestFirst

/** The running stories of one person. A plan can have several of them. */
data class ProfileStories(
    /** Oldest first. Null while only the profile says that there is a story. */
    val order: List<String>?,
    /** Where a tap begins: the first one that was not watched, else the oldest. */
    val first: String,
    val areSeen: Boolean,
) {
    companion object {
        /** @param known the story that the profile itself names. */
        fun of(
            person: String,
            tray: List<Story>,
            known: String?,
            now: Instant,
        ): ProfileStories? {
            val own = tray.filter { it.user.id == person && !it.hasEnded(now) }.oldestFirst()
            val start = own.firstOrNull { !it.seen } ?: own.firstOrNull()
            return when {
                start != null -> ProfileStories(own.map(Story::id), start.id, own.all(Story::seen))
                known != null -> ProfileStories(null, known, false)
                else -> null
            }
        }
    }
}
