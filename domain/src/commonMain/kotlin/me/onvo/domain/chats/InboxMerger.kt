package me.onvo.domain.chats

import kotlin.time.Instant

/** What one paged source has loaded so far. */
data class InboxSlice(
    val entries: List<InboxEntry>,
    val health: Health = Health.Ready,
    val hasMore: Boolean = false,
    /** The date of the oldest loaded row, also when a filter hides that row. */
    val oldest: Instant? = null,
) {
    enum class Health { Waiting, Ready, Failed }

    /** A source that failed must not hold back the others. */
    val canGrow: Boolean get() = hasMore && health == Health.Ready
    internal val end: Instant get() = oldest ?: Instant.DISTANT_FUTURE
}

/**
 * Turns several lists that load page by page into one.
 *
 * The sources end at different dates. A row older than the end of another source waits: that
 * source could still bring something newer, which would push in above the reader.
 */
object InboxMerger {
    fun rows(slices: List<InboxSlice>): List<InboxEntry> {
        val mark = watermark(slices)
        return slices
            .flatMap { it.entries }
            .filter { it.date >= mark }
            .sortedWith(InboxEntry.Order)
            // A chat that got a message while pages loaded can be in two of them.
            .distinctBy { it.id }
    }

    /** The places of the sources to read on, so that the list can grow. */
    fun lagging(slices: List<InboxSlice>): List<Int> {
        val mark = watermark(slices)
        return slices.indices.filter { slices[it].canGrow && slices[it].end >= mark }
    }

    /** Nothing older than this can be shown yet. */
    fun watermark(slices: List<InboxSlice>): Instant = slices.filter { it.canGrow }.maxOfOrNull { it.end } ?: Instant.DISTANT_PAST
}

/** Keeps the rows still while somebody reads further down. */
object InboxHold {
    data class Held(
        val rows: List<InboxEntry>,
        /** Something newer waits at the top. */
        val hasNews: Boolean,
    )

    /**
     * The rows in their old places, with what changed inside them.
     *
     * @param shown the rows as they were when the reader left the top.
     * @param fresh the rows as they are now.
     */
    fun apply(
        shown: List<InboxEntry>,
        fresh: List<InboxEntry>,
    ): Held {
        val end = shown.lastOrNull()?.date ?: return Held(fresh, false)
        val old = shown.associateBy { it.id }
        var hasNews = false
        val rows =
            fresh.mapNotNull { entry ->
                val before = old[entry.id]
                val isNewer = if (before == null) entry.date > end else entry.date > before.date
                if (isNewer) hasNews = true
                if (isNewer) before else entry
            }
        return Held(rows.sortedWith(InboxEntry.Order), hasNews)
    }
}
