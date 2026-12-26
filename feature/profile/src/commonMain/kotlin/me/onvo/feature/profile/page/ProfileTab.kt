package me.onvo.feature.profile.page

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.navigation.AppLink

/** The lists of a profile, in the order of the tab bar. */
enum class ProfileTab(
    /** Key of the title in the string tables. */
    val title: String,
) {
    Posts("profile.tabs.posts"),
    Games("profile.tabs.games"),

    /** Only answers to questions, although the route of the server is called replies. */
    Answers("profile.tabs.answers"),
    Saved("profile.tabs.saved"),
    ;

    companion object {
        /** A tab without games says nothing, and saved posts are for their owner only. */
        fun shown(
            isSelf: Boolean,
            games: Int,
        ): ImmutableList<ProfileTab> = entries
            .filter { tab ->
                when (tab) {
                    Posts, Answers -> true
                    Games -> games > 0
                    Saved -> isSelf
                }
            }.toImmutableList()

        fun of(section: AppLink.ProfileSection?): ProfileTab = when (section) {
            AppLink.ProfileSection.Games -> Games
            AppLink.ProfileSection.Replies -> Answers
            AppLink.ProfileSection.Saved -> Saved
            AppLink.ProfileSection.Posts, null -> Posts
        }
    }
}
