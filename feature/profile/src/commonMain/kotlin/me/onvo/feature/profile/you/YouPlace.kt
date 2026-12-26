package me.onvo.feature.profile.you

import me.onvo.design.icons.OnvoIcon
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.BuildSection
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** Everything that belongs to an account and has no tab of its own. */
enum class YouPlace(
    /** Key of the title in the string tables. */
    val title: String,
    val icon: OnvoIcon,
) {
    Membership("membership.title", OnvoIcon.Verified),
    MyLink("mylink.title", OnvoIcon.QrCode),
    Notifications("shell.nav.notifications", OnvoIcon.Bell),
    SavedPosts("games.library.posts", OnvoIcon.Bookmark),
    Comments("you.comments", OnvoIcon.Comment),
    Projects("you.projects", OnvoIcon.Hammer),
    Library("you.library", OnvoIcon.Library),
    Music("you.music", OnvoIcon.Music),
    Settings("settings.title", OnvoIcon.Settings),
    Help("settings.about.help", OnvoIcon.Support),
    Privacy("settings.about.privacy", OnvoIcon.Shield),
    Terms("settings.about.terms", OnvoIcon.Document),
    ;

    fun open(navigator: Navigator) {
        when (this) {
            Membership -> navigator.open(AppLink.Membership())
            MyLink -> navigator.present(Sheet.MyLink)
            Notifications -> navigator.open(Route.Notifications)
            SavedPosts -> navigator.open(Route.Bookmarks)
            Comments -> navigator.open(Route.MyComments)
            Projects -> {
                navigator.show(BuildSection.Projects)
                navigator.open(null, AppTab.Build)
            }
            Library -> navigator.open(Route.Library())
            Music -> navigator.open(Route.Music())
            Settings -> navigator.open(Route.Settings())
            Help -> navigator.openUrl("mailto:support@onvo.me")
            Privacy -> navigator.present(Sheet.Page("https://onvo.me/privacy"))
            Terms -> navigator.present(Sheet.Page("https://onvo.me/terms"))
        }
    }

    companion object {
        /** One tap away on the profile. The bar above has the link, the notifications and the settings already. */
        val shortcuts = listOf(Membership, SavedPosts, Projects, Library, Music, Comments)
        val account = listOf(Membership, MyLink, Notifications)
        val collected = listOf(SavedPosts, Library, Projects, Comments, Music)
        val about = listOf(Settings, Help, Privacy, Terms)

        /** What works without an account. */
        val guests = listOf(Music, Settings, Help, Privacy, Terms)
    }
}
