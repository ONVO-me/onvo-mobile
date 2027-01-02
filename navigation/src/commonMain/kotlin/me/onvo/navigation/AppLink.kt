package me.onvo.navigation

import kotlinx.serialization.Serializable

/**
 * What a web address, a push notification or a QR code points at.
 *
 * Reading a link never loads anything and never acts. The router decides what opening it
 * means, so a tapped invitation can show a room but cannot join it.
 */
@Serializable
sealed interface AppLink {
    @Serializable
    enum class HomeFeed { ForYou, Games, Following }

    @Serializable
    enum class LibraryShelf { Saved, Played }

    @Serializable
    enum class ProjectFilter { All, Published, Drafts, Live }

    @Serializable
    enum class ProfileSection { Posts, Games, Replies, Saved }

    /** The sheet a story opens with, for a push about it. */
    @Serializable
    enum class StoryPanel { Comments, Viewers, Likes }

    /** Part of a project page in Build. */
    @Serializable
    enum class ProjectSection { Link, Artwork, Settings, Builds, Review }

    @Serializable
    enum class Plan { Plus, Creator }

    /** The places for questions beside the inbox. */
    @Serializable
    enum class InboxShelf { Archive, Answered, Sent }

    /** The words after /settings/. [slug] differs where the app has a better name. */
    @Serializable
    enum class SettingsSection(
        val slug: String,
    ) {
        Account("account"),
        Appearance("appearance"),
        Crew("crew"),
        Inbox("inbox"),
        Notifications("notifications"),
        Profile("profile"),
        Safety("safety"),
        Sessions("sessions"),
        Agents("mcp"),
        Membership("premium"),
    }

    @Serializable
    data class Home(
        val feed: HomeFeed = HomeFeed.ForYou,
    ) : AppLink

    @Serializable
    data class Thread(
        val post: String,
        val message: String? = null,
    ) : AppLink

    @Serializable
    data class Story(
        val id: String,
        val owner: String? = null,
        val panel: StoryPanel? = null,
    ) : AppLink

    /** A handle without the @, or an account ID from a push. */
    @Serializable
    data class Profile(
        val handle: String,
        val section: ProfileSection? = null,
    ) : AppLink

    /** A member's message link: their profile with the anonymous question box open. */
    @Serializable
    data class Ask(
        val handle: String,
    ) : AppLink

    @Serializable
    data class FeedCategory(
        val slug: String,
    ) : AppLink

    @Serializable
    data object Bookmarks : AppLink

    @Serializable
    data object Notifications : AppLink

    @Serializable
    data class Store(
        val category: String? = null,
    ) : AppLink

    @Serializable
    data class Game(
        val id: String,
    ) : AppLink

    @Serializable
    data class GameReplies(
        val id: String,
        val comment: String? = null,
    ) : AppLink

    /** A published game, or a private `link_…` build. */
    @Serializable
    data class Play(
        val id: String,
    ) : AppLink

    /** A personal link of an interactive game (`/g/<game>/i/<id>`). */
    @Serializable
    data class PersonalLink(
        val game: String,
        val id: String,
    ) : AppLink

    @Serializable
    data class Preview(
        val game: String,
        val version: Int,
    ) : AppLink

    @Serializable
    data class Room(
        val game: String,
        val id: String,
    ) : AppLink

    /** The directory, limited to these games when there are any. */
    @Serializable
    data class Rooms(
        val games: List<String> = emptyList(),
    ) : AppLink

    @Serializable
    data class CreateRoom(
        val game: String,
    ) : AppLink

    @Serializable
    data class Library(
        val shelf: LibraryShelf = LibraryShelf.Saved,
    ) : AppLink

    @Serializable
    data object Build : AppLink

    @Serializable
    data class Remix(
        val game: String,
    ) : AppLink

    @Serializable
    data class Projects(
        val filter: ProjectFilter = ProjectFilter.All,
    ) : AppLink

    @Serializable
    data class Project(
        val id: String,
        val section: ProjectSection? = null,
    ) : AppLink

    @Serializable
    data object Inbox : AppLink

    @Serializable
    data class Shelf(
        val shelf: InboxShelf,
    ) : AppLink

    @Serializable
    data class Direct(
        val handle: String,
    ) : AppLink

    @Serializable
    data class Group(
        val id: String,
    ) : AppLink

    @Serializable
    data class Question(
        val id: String,
    ) : AppLink

    @Serializable
    data object MyLink : AppLink

    @Serializable
    data class NewPost(
        val words: String,
    ) : AppLink

    @Serializable
    data object NewStory : AppLink

    @Serializable
    data object Looks : AppLink

    @Serializable
    data object Ring : AppLink

    @Serializable
    data class Settings(
        val section: SettingsSection? = null,
    ) : AppLink

    /** The plans of the app. The price page of the website must not open inside the app. */
    @Serializable
    data class Membership(
        val plan: Plan? = null,
    ) : AppLink

    @Serializable
    data object SignIn : AppLink

    /** From a mail. The token belongs to one account, whoever is signed in. */
    @Serializable
    data class ResetPassword(
        val token: String,
    ) : AppLink

    @Serializable
    data class VerifyEmail(
        val token: String,
    ) : AppLink

    /** An AI agent that waits for permission. */
    @Serializable
    data class AgentRequest(
        val id: String,
    ) : AppLink

    /** Consent for another ONVO app that asks to use this account. */
    @Serializable
    data class Authorize(
        val url: String,
    ) : AppLink

    /** One of our pages without a screen in the app, such as the terms. */
    @Serializable
    data class Page(
        val url: String,
    ) : AppLink

    companion object
}
