package me.onvo.shared.posts

/** Where a post stands. It decides what a list does when a post is hidden or written. */
sealed interface PostPlace {
    /** "For you". */
    data object Home : PostPlace

    data object Following : PostPlace

    /** Posts of everybody, newest first, for guests. */
    data object Latest : PostPlace

    data object Topic : PostPlace

    data class Profile(
        val userId: String,
    ) : PostPlace

    data object Bookmarks : PostPlace

    /** What this person wrote below posts. */
    data object MyComments : PostPlace

    /** "Hide this post" is about feeds. Who opens a profile or the bookmarks wants to see everything. */
    val removesHidden: Boolean
        get() =
            when (this) {
                Home, Following, Latest, Topic -> true
                is Profile, Bookmarks, MyComments -> false
            }

    /** Only the ranked feeds learn from what was on screen. */
    val reportsVisits: Boolean get() = this == Home || this == Following
}
