package me.onvo.core.paging

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError

/** The state of the first page. */
sealed interface PagedPhase {
    data object Idle : PagedPhase

    data object Loading : PagedPhase

    data object Loaded : PagedPhase

    /** Nothing to show. A failed refresh is in [PagedState.refreshError] instead. */
    data class Failed(
        val error: AppError,
    ) : PagedPhase
}

data class PagedState<T>(
    val items: ImmutableList<T> = persistentListOf(),
    val phase: PagedPhase = PagedPhase.Idle,
    /** Newer rows are on their way and the ones on screen may be old. */
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val refreshError: AppError? = null,
    /** The next page failed. The list waits for `loadMore()` instead of trying on every scroll. */
    val moreError: AppError? = null,
    val hasMore: Boolean = false,
) {
    /** The server answered and there is nothing. */
    val isEmpty: Boolean get() = phase == PagedPhase.Loaded && items.isEmpty()

    /** Nothing is known yet: the place for skeletons. */
    val isFirstLoad: Boolean get() = phase == PagedPhase.Idle || phase == PagedPhase.Loading

    /** Why there is nothing to show. */
    val error: AppError? get() = (phase as? PagedPhase.Failed)?.error
}
