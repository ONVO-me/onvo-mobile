package me.onvo.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Screens that are pushed on the stack of a tab.
 *
 * A route carries IDs only, so that it survives the end of the process. What the tapped card
 * already knows stays in the memory of the repositories (`peek(id)`), which lets the next
 * screen paint at once.
 */
@Serializable
sealed interface Route : NavKey {
    /** The first screen of a tab. */
    @Serializable
    data class Root(
        val tab: AppTab,
    ) : Route

    // People and posts

    @Serializable
    data class Thread(
        val postId: String,
        val messageId: String? = null,
        /** Opens with the keyboard up, to answer the reply or the post. */
        val writes: Boolean = false,
    ) : Route

    /** [handle] is a username without its @, or an account ID from a push. */
    @Serializable
    data class Profile(
        val handle: String,
        val section: AppLink.ProfileSection? = null,
        /** Opens with the anonymous question box ready to type. */
        val asks: Boolean = false,
        /** Starts this story once the profile is there. */
        val story: String? = null,
    ) : Route

    @Serializable
    data class Followers(
        val username: String,
    ) : Route

    @Serializable
    data class Following(
        val username: String,
    ) : Route

    @Serializable
    data class Affiliates(
        val username: String,
    ) : Route

    @Serializable
    data class Category(
        val slug: String,
    ) : Route

    @Serializable
    data object Search : Route

    @Serializable
    data object Bookmarks : Route

    @Serializable
    data object Notifications : Route

    @Serializable
    data object FollowRequests : Route

    // Games

    @Serializable
    data class Game(
        val id: String,
        val focus: GameFocus? = null,
    ) : Route

    @Serializable
    data class GameReplies(
        val id: String,
        val commentId: String? = null,
    ) : Route

    @Serializable
    data class Genre(
        val category: String,
    ) : Route

    /** The games that everybody makes a link of their own from. */
    @Serializable
    data object InteractiveGames : Route

    /** The room directory, for one game or for all of them. */
    @Serializable
    data class Rooms(
        val gameId: String? = null,
    ) : Route

    @Serializable
    data class Library(
        val shelf: AppLink.LibraryShelf = AppLink.LibraryShelf.Saved,
    ) : Route

    /** Finds games in the Store, or on one shelf of the library. */
    @Serializable
    data class GameSearch(
        val shelf: AppLink.LibraryShelf? = null,
    ) : Route

    // Messages

    /** [handle] is the username of the other person, or an account ID from a push. */
    @Serializable
    data class Direct(
        val handle: String,
    ) : Route

    @Serializable
    data class Group(
        val id: String,
    ) : Route

    @Serializable
    data class GroupInfo(
        val id: String,
    ) : Route

    @Serializable
    data class Question(
        val messageId: String,
    ) : Route

    /** Archived questions, or the ones this person asked. */
    @Serializable
    data class InboxShelf(
        val shelf: AppLink.InboxShelf,
    ) : Route

    // Build (pushed inside Games tab in ONVO 4.0.1)

    @Serializable
    data object Create : Route

    @Serializable
    data object Projects : Route

    @Serializable
    data object BuildChats : Route

    @Serializable
    data class BuildChat(
        val id: String,
    ) : Route

    @Serializable
    data class Analytics(
        val gameId: String? = null,
    ) : Route

    @Serializable
    data class Project(
        val id: String,
        val section: AppLink.ProjectSection? = null,
        /** Opens the preview of this version. */
        val version: Int? = null,
    ) : Route

    /**
     * The home of the settings, or one section. [focus] is the name of a row there, which the
     * page scrolls to and lights up for a moment.
     */
    @Serializable
    data class Settings(
        val section: AppLink.SettingsSection? = null,
        val focus: String? = null,
    ) : Route

    /** A page below a section of the settings. Links never lead here. */
    @Serializable
    data class SettingsPage(
        val page: SettingsSubpage,
    ) : Route

    // Tools of the composer that also stand alone

    @Serializable
    data class Music(
        val query: String? = null,
    ) : Route

    @Serializable
    data class Browser(
        val url: String,
    ) : Route

    @Serializable
    data object MyComments : Route
}

/**
 * Pages with controls of their own at the lower edge, such as a field to write in. The bottom bar
 * makes room for them.
 */
val Route.hidesTabBar: Boolean
    get() =
        when (this) {
            is Route.Thread, is Route.Direct, is Route.Group, is Route.Question, is Route.GameReplies, is Route.Browser, is Route.BuildChat, Route.Create, Route.Projects -> true
            else -> false
        }

@Serializable
enum class SettingsSubpage { BlockedAccounts, BlockedWords, DirectCountries, QuestionCountries, CloseAccount, Help, Licenses }

/** Where the page of a game scrolls to, or what it does, once it is there. */
@Serializable
enum class GameFocus { Ratings, Replies, Play }
