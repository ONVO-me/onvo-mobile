package me.onvo.feature.stories.logic

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.GameAddress
import me.onvo.domain.stories.Story
import me.onvo.shared.people.mention.Mentions

/**
 * The words of a story and what stands below them. The composer puts the names and links of
 * stickers on lines of their own at the end, because nobody can tap a picture.
 */
@Immutable
data class StoryText(
    val text: String = "",
    /** What stands alone below the words. The viewer shows it as buttons. */
    val tags: ImmutableList<StoryTag> = persistentListOf(),
) {
    val isEmpty: Boolean get() = text.isEmpty() && tags.isEmpty()

    companion object {
        private val space = Regex("\\s+")

        fun of(words: String): StoryText {
            val lines = words.split('\n')
            var end = lines.size
            val tags = ArrayDeque<StoryTag>()
            while (end > 0) {
                val line = lines[end - 1].trim()
                if (line.isNotEmpty()) {
                    val found = line.split(space).map(::tag)
                    if (null in found) break
                    tags.addAll(0, found.filterNotNull())
                }
                end--
            }
            return StoryText(lines.take(end).joinToString("\n").trim(), tags.distinctBy { it.raw.lowercase() }.toImmutableList())
        }

        private fun tag(word: String): StoryTag? {
            if (address.matches(word)) return StoryTag.Link(word)
            val name = Mentions.find(word).singleOrNull() ?: return null
            return if (name.range == word.indices) StoryTag.Person(word, name.username) else null
        }

        private val address = Regex("https?://[^\\s/]+\\.\\S+", RegexOption.IGNORE_CASE)
    }
}

@Immutable
sealed interface StoryTag {
    val raw: String

    data class Person(
        override val raw: String,
        val username: String,
    ) : StoryTag

    data class Link(
        override val raw: String,
    ) : StoryTag {
        /** Where it leads, short enough for a button. */
        val host: String
            get() =
                raw
                    .substringAfter("://")
                    .substringBefore('/')
                    .substringBefore('?')
                    .removePrefix("www.")
                    .ifEmpty { raw }
    }
}

/** The address that leads everybody to this story: `onvo.me/ava?story=5`. */
fun Story.address(site: String = GameAddress.SITE): String = site.trimEnd('/') + "/" + user.username + "?story=" + id
