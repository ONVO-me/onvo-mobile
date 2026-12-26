package me.onvo.feature.people.follows

import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedState
import me.onvo.domain.people.Author

enum class FollowsSide { Followers, Following }

data class FollowsState(
    val username: String,
    val side: FollowsSide,
    /** False for a guest, who sees a reason to sign in instead of the lists. */
    val isMember: Boolean = true,
    /** The numbers in the tabs. Null until the profile is there. */
    val followerCount: Int? = null,
    val followingCount: Int? = null,
    val isOwn: Boolean = false,
    /** The profile could not be loaded, so there is no list to ask for. */
    val error: AppError? = null,
    val followers: PagedState<Author> = PagedState(),
    val following: PagedState<Author> = PagedState(),
    /** Taken out of the own followers here. They leave at once, and come back when it fails. */
    val removed: PersistentSet<String> = persistentSetOf(),
) {
    /** The rows of one side, without the followers that were just removed. */
    fun list(side: FollowsSide): PagedState<Author> = when (side) {
        FollowsSide.Following -> following
        FollowsSide.Followers ->
            if (!isOwn || followers.items.none { it.id in removed }) {
                followers
            } else {
                followers.copy(items = followers.items.removingRemoved(removed))
            }
    }
}

sealed interface FollowsIntent {
    /** The page came on screen. */
    data object Appear : FollowsIntent

    data class Show(
        val side: FollowsSide,
    ) : FollowsIntent

    data class Seen(
        val side: FollowsSide,
        val person: Author,
    ) : FollowsIntent

    data class Refresh(
        val side: FollowsSide,
    ) : FollowsIntent

    data class Retry(
        val side: FollowsSide,
    ) : FollowsIntent

    data class More(
        val side: FollowsSide,
    ) : FollowsIntent
}

sealed interface FollowsEffect {
    /** The account just became private, so its lists are closed. */
    data object Close : FollowsEffect
}
