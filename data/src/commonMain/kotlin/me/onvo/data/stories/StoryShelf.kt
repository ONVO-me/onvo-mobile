package me.onvo.data.stories

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryTray
import me.onvo.domain.stories.oldestFirst

/**
 * All stories this login knows. Changes that were made here, and that an answer may not know about
 * yet, win over it.
 */
internal class StoryShelf(
    private val now: () -> Instant,
    /** A like that is on its way. */
    private val wantedLike: (String) -> Boolean?,
) {
    private data class Shelf(
        val tray: StoryTray = StoryTray(),
        /** Opened by a link or a notification, and not in the row. */
        val visitors: Map<String, Story> = emptyMap(),
        /** The server said that these are gone. */
        val gone: Set<String> = emptySet(),
        val removed: Set<String> = emptySet(),
        val seen: Set<String> = emptySet(),
        val captions: Map<String, String?> = emptyMap(),
        /** The open viewers. For a moment there are two, when one makes room for the next. */
        val viewers: Set<String> = emptySet(),
    ) {
        fun story(id: String): Story? = tray.stories.firstOrNull { it.id == id } ?: visitors[id]

        fun with(stories: List<Story>): Shelf = copy(tray = tray.copy(stories = stories.toImmutableList()))
    }

    private val shelf = MutableStateFlow(Shelf())
    private val shown = MutableStateFlow(StoryTray())

    val tray: StateFlow<StoryTray> = shown.asStateFlow()
    val isWatched: Boolean get() = shelf.value.viewers.isNotEmpty()

    fun story(id: String): Story? = shelf.value.story(id)

    fun observe(id: String): Flow<Story?> = shelf.map { it.story(id) }.distinctUntilChanged()

    fun isOver(story: Story): Boolean = story.id in shelf.value.gone || story.hasEnded(now())

    /** Everything known of the person behind this story, the oldest first. */
    fun series(of: Story): List<Story> {
        val all = shelf.value
        val theirs =
            (all.tray.stories + all.visitors.values)
                .filter { it.user.id == of.user.id && (it.id == of.id || !isOver(it)) }
                .distinctBy { it.id }
        return if (theirs.isEmpty()) listOf(of) else theirs.oldestFirst()
    }

    // Loading

    fun begin() = edit { it.copy(tray = it.tray.copy(isLoading = true)) }

    fun fail(error: AppError) = edit { it.copy(tray = it.tray.copy(isLoading = false, error = error)) }

    /** @param isFresh false for the answer of the last visit. */
    fun show(
        stories: List<Story>,
        isFresh: Boolean,
    ) = edit { all ->
        val rows = stories.distinctBy { it.id }.filter { it.id !in all.removed && it.id !in all.gone && !it.hasEnded(now()) }
        val tray =
            StoryTray(
                stories = rows.map { it.merged(all) }.toImmutableList(),
                isLoaded = isFresh || all.tray.isLoaded || rows.isNotEmpty(),
                isLoading = !isFresh,
            )
        all.copy(tray = tray)
    }

    /** The answer came while somebody watches, so the row stays as it is. */
    fun skip() = edit { it.copy(tray = it.tray.copy(isLoading = false)) }

    fun visit(stories: List<Story>) = edit { all -> all.copy(visitors = all.visitors + stories.associate { it.id to it.merged(all) }) }

    private fun Story.merged(all: Shelf): Story {
        var story = this
        if (id in all.seen) story = story.copy(seen = true)
        if (id in all.captions) story = story.copy(caption = all.captions[id])
        return wantedLike(id)?.let(story::with) ?: story
    }

    // The viewer

    fun startWatching(viewer: String) = edit { it.copy(viewers = it.viewers + viewer) }

    /** True when the last one closed. */
    fun stopWatching(viewer: String): Boolean {
        if (viewer !in shelf.value.viewers) return false
        edit { it.copy(viewers = it.viewers - viewer) }
        if (isWatched) return false
        edit { it.copy(visitors = emptyMap()) }
        prune()
        return true
    }

    fun saw(id: String) {
        edit { it.copy(seen = it.seen + id) }
        change(id) { it.copy(seen = true) }
    }

    /** Takes out what has ended while it was on screen. True when there was something. */
    fun prune(): Boolean {
        if (isWatched) return false
        val before = shelf.value.tray.stories.size
        edit { all -> all.with(all.tray.stories.filter { it.id !in all.gone && !it.hasEnded(now()) }) }
        return shelf.value.tray.stories.size < before
    }

    fun isGone(id: String) {
        edit { it.copy(gone = it.gone + id) }
        prune()
    }

    // Changing

    fun change(
        id: String,
        change: (Story) -> Story,
    ) = edit { all ->
        val next =
            if (all.tray.stories.any { it.id == id }) all.with(all.tray.stories.map { if (it.id == id) change(it) else it }) else all
        next.visitors[id]?.let { next.copy(visitors = next.visitors + (id to change(it))) } ?: next
    }

    fun setCaption(
        id: String,
        caption: String?,
    ) {
        edit { it.copy(captions = it.captions + (id to caption)) }
        change(id) { it.copy(caption = caption) }
    }

    /** Takes it out and returns how to put it back. */
    fun remove(id: String): () -> Unit {
        val before = shelf.value.tray.stories
        edit { all -> all.copy(removed = all.removed + id).with(all.tray.stories.filter { it.id != id }) }
        return {
            edit { all ->
                val place = before.indexOfFirst { it.id == id }
                val stories = all.tray.stories
                val isBack = place < 0 || stories.any { it.id == id }
                val next = if (isBack) stories else stories.toMutableList().apply { add(minOf(place, size), before[place]) }
                all.copy(removed = all.removed - id).with(next)
            }
        }
    }

    fun clear() = edit { Shelf() }

    private fun edit(change: (Shelf) -> Shelf) {
        shelf.update(change)
        shown.update { shelf.value.tray }
    }
}
