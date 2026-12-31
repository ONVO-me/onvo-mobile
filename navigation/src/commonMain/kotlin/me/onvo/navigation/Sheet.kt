package me.onvo.navigation

import kotlinx.serialization.Serializable

/** Sheets that can open from anywhere. A sheet that belongs to one screen stays in that screen. */
@Serializable
sealed interface Sheet {
    @Serializable
    data class SignIn(
        val reason: SignInReason = SignInReason.General,
    ) : Sheet

    @Serializable
    data class Compose(
        val draft: ComposeDraft = ComposeDraft(),
    ) : Sheet

    @Serializable
    data class ComposeStory(
        val draft: StoryDraft = StoryDraft(),
    ) : Sheet

    /** People, groups, a post, a story or a link. With a room it is an invitation to it. */
    @Serializable
    data class ShareGame(
        val gameId: String,
        val room: ShareRoom? = null,
    ) : Sheet

    /** A post, a profile, the own message link or a question: to chats, as a link or as a picture. */
    @Serializable
    data class Share(
        val item: ShareItem,
        /** Opens on the picture instead of the link. */
        val showsCard: Boolean = false,
    ) : Sheet

    /** Without a game the sheet starts with choosing one. */
    @Serializable
    data class CreateRoom(
        val gameId: String? = null,
    ) : Sheet

    @Serializable
    data class RoomPreview(
        val gameId: String,
        val roomId: String,
    ) : Sheet

    /** Tells ONVO about a public room. */
    @Serializable
    data class ReportRoom(
        val gameId: String,
        val roomId: String,
        val name: String,
    ) : Sheet

    @Serializable
    data class Report(
        val kind: ReportKind,
        val id: String,
    ) : Sheet

    @Serializable
    data class Membership(
        val plan: AppLink.Plan? = null,
        val topic: MembershipTopic? = null,
    ) : Sheet

    @Serializable
    data object MyLink : Sheet

    /** Everything about the own profile. The page in the settings opens it too. */
    @Serializable
    data object EditProfile : Sheet

    /** Three ways to begin a game: with files, with an agent or with an empty draft. */
    @Serializable
    data object NewGame : Sheet

    /**
     * Turns game files into a private build, of this project or of a new one. A build takes the
     * listing as the server has it, so a project with unsaved edits saves them first. An upload
     * that runs already is shown instead.
     */
    @Serializable
    data class ImportGame(
        val gameId: String? = null,
    ) : Sheet

    /** Hands one project to an AI agent, which sends private builds of it. */
    @Serializable
    data class HandToAgent(
        val gameId: String,
    ) : Sheet

    /** Connects the creator's Cloud Builder AI (Codex / Claude Code) on their private machine. */
    @Serializable
    data class BuilderConnect(
        val isIdeaWaiting: Boolean = false,
    ) : Sheet

    @Serializable
    data class ResetPassword(
        val token: String,
    ) : Sheet

    /** A new password with a code from a mail, for somebody who is signed in and forgot the old one. */
    @Serializable
    data class RecoverPassword(
        val email: String,
    ) : Sheet

    @Serializable
    data class VerifyEmail(
        val token: String,
    ) : Sheet

    @Serializable
    data class AgentRequest(
        val id: String,
    ) : Sheet

    @Serializable
    data class Authorize(
        val url: String,
    ) : Sheet

    /** One of our web pages without a screen in the app, such as the terms. */
    @Serializable
    data class Page(
        val url: String,
    ) : Sheet

    /** The story viewer covers everything. */
    @Serializable
    data class Story(
        val id: String,
        /** The stories to go on with. Null is everything of this person. Empty begins with the first unseen one. */
        val order: List<String>? = null,
        /** Whose profile helps when the story is gone. */
        val owner: String? = null,
        val panel: AppLink.StoryPanel? = null,
    ) : Sheet

    /** Streamlined Remix sheet opened from Build or Game detail. */
    @Serializable
    data class Remix(
        val gameId: String,
    ) : Sheet

    /** Gift ONVO Plus to a friend (`GET subscriptions/gifts/offer/{account}`). */
    @Serializable
    data class Gift(
        val userId: String,
        val username: String,
        val displayName: String? = null,
        val avatarUrl: String? = null,
        val isForRoom: Boolean = false,
    ) : Sheet

    /** Custom story ring picker for ONVO Plus (`PUT settings/story-ring`). */
    @Serializable
    data class StoryRing(
        val trying: String? = null,
    ) : Sheet

    /** Celebration sheet shown when a user receives a Plus gift. */
    @Serializable
    data class GiftArrival(
        val order: String,
    ) : Sheet

    /** Pin a game on the creator's profile with an optional note (up to 3 pinned games). */
    @Serializable
    data class PinGame(
        val gameId: String,
    ) : Sheet

    /** Send private feedback to a game's creator. */
    @Serializable
    data class Feedback(
        val gameId: String,
        val gameTitle: String,
    ) : Sheet

    /** Help for users who forgot their email/username/provider during sign-in. */
    @Serializable
    data object SignInHelp : Sheet
}

/** What a guest wanted to do. The sign-in sheet says why an account helps with exactly that. */
@Serializable
enum class SignInReason {
    General,
    Post,
    React,
    Follow,
    Save,
    Rate,
    Bookmarks,
    Notifications,
    Messages,
    Profile,
    Build,
    Host,
    Join,
    Library,
    Settings,
    Approve,
    Plans,
}

/** What led to the plans, so that they open with the right plan and benefit. */
@Serializable
enum class MembershipTopic { Rooms, Voice, Messages, Builder, Remix, Badge, Profile, Links, Themes, Crew, Photos, Restore, Stories }

/** Games and their replies have an endpoint of their own. */
@Serializable
enum class ReportKind { Message, User, Story, Post, Game }

/** How a game is attached: as a recommendation, a call for players or an open room. */
@Serializable
enum class ShareKind { Game, Invite, Room }

@Serializable
data class ShareRoom(
    val id: String,
    val name: String,
)

/** What the composer starts with. */
@Serializable
data class ComposeDraft(
    val text: String = "",
    val gameId: String? = null,
    val room: ShareRoom? = null,
    val kind: ShareKind = ShareKind.Game,
    /** Opens the photo picker at once. */
    val startsWithPhotos: Boolean = false,
    /** Pictures that another app shared, as `content://` addresses. */
    val media: List<String> = emptyList(),
    /** Quotes this post. */
    val quotePostId: String? = null,
)

/** What a new story starts with. Without a game the photo library opens first. */
@Serializable
data class StoryDraft(
    val gameId: String? = null,
    val room: ShareRoom? = null,
    val kind: ShareKind = ShareKind.Game,
)
