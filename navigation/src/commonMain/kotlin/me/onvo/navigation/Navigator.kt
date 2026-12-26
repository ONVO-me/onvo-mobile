package me.onvo.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The only way to go somewhere else. The shell in `:composeApp` implements it.
 *
 * Screens take it from [LocalNavigator]. View models never see it: they send an effect and
 * their `XxxRoot` calls the navigator.
 */
@Stable
interface Navigator {
    val tab: StateFlow<AppTab>

    /** False for a guest who looks around without an account. */
    val isMember: StateFlow<Boolean>

    /**
     * Pushes on the current tab, so the way back leads where the person came from.
     *
     * [cover] names the picture that was tapped, the same name its [coverSource] has. It grows
     * into the page.
     */
    fun open(
        route: Route,
        cover: String? = null,
    )

    /** Switches to a tab and shows exactly this there. */
    fun open(
        route: Route?,
        tab: AppTab,
    )

    /**
     * Opens what was chosen from the list of a tab. Where there is room it stands beside the list,
     * in place of the page that was there. Everywhere else this is [open].
     */
    fun choose(
        route: Route,
        cover: String? = null,
    ) = open(route, cover)

    /** The page beside the list of the open tab, so that the list can mark its row. Null without two sides. */
    val chosen: StateFlow<Route?> get() = NothingChosen

    /**
     * The list of a [tab] knows that there is nothing in it, or that there is something now. An
     * empty one gets the whole page, also where there is room for a page beside it.
     */
    fun tellEmpty(
        tab: AppTab,
        isEmpty: Boolean,
    ) = Unit

    /** Follows a link the way a tapped web address or a push does. */
    fun open(link: AppLink)

    /**
     * An address somebody tapped in a text. The page of one of ours opens on top of this one, so
     * the way back leads to where it was read. Everything else goes to the browser.
     */
    fun openUrl(url: String)

    fun present(sheet: Sheet)

    /** Closes the sheet on top, if there is one. */
    fun dismiss()

    /** One step back: the sheet, then the pushed screen, then the first tab. */
    fun back()

    /** Runs [action] for a member. A guest sees the sign-in sheet, and [action] runs after it. */
    fun asMember(
        reason: SignInReason,
        action: () -> Unit,
    )

    /** Choices inside a tab that a link can make too. */
    val homeFeed: StateFlow<AppLink.HomeFeed>
    val gamesSection: StateFlow<GamesSection>
    val libraryShelf: StateFlow<AppLink.LibraryShelf>
    val buildSection: StateFlow<BuildSection>
    val projectFilter: StateFlow<AppLink.ProjectFilter>

    fun show(feed: AppLink.HomeFeed)

    fun show(section: GamesSection)

    fun show(shelf: AppLink.LibraryShelf)

    fun show(section: BuildSection)

    fun show(filter: AppLink.ProjectFilter)

    /** A link asked for the rooms of several games. The room directory takes them. */
    val roomGames: Handover<List<String>>

    /** The ID of a game to start from in Build. */
    val remix: Handover<String>

    /** The address (`content://`) of a game file that another app handed over. Build takes it. */
    val importFile: Handover<String>

    /** The message a tapped push is about. The chat that opens takes it, goes there and marks it. */
    val pushedMessage: Handover<PushTarget.Place>

    /** Taps on the tab that is already open at its root: scroll to the top, then refresh. */
    fun retaps(tab: AppTab): Flow<Unit>
}

private val NothingChosen = MutableStateFlow<Route?>(null)

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator") }
