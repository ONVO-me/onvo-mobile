package me.onvo.composeApp.shell

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.GamesSection
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** One pushed page. The [id] tells two pages with the same route apart, so each keeps its own state. */
@Serializable
data class PushedPage(
    val id: Int,
    val route: Route,
    val cover: String? = null,
)

@Serializable
data class OpenSheet(
    val id: Int,
    val sheet: Sheet,
)

/** Where the app is. All of it survives the end of the process. */
@Serializable
data class ShellPlace(
    /** Whose screens these are. Null for a guest. */
    val account: String? = null,
    val tab: AppTab = AppTab.Home,
    /** The pushed pages of each tab, without its root. */
    val stacks: Map<AppTab, List<PushedPage>> = emptyMap(),
    /** The last one is on top. */
    val sheets: List<OpenSheet> = emptyList(),
    val homeFeed: AppLink.HomeFeed = AppLink.HomeFeed.ForYou,
    val gamesSection: GamesSection = GamesSection.Store,
    val libraryShelf: AppLink.LibraryShelf = AppLink.LibraryShelf.Saved,
    val projectFilter: AppLink.ProjectFilter = AppLink.ProjectFilter.All,
    /** Counts the accounts that were here, so that the first screens of the tabs start fresh as well. */
    val visit: Int = 0,
    /** There is room for a list and what was chosen from it. */
    val isWide: Boolean = false,
    /** Tabs whose list is known to be empty. It explains itself better with the whole page. */
    val emptyLists: Set<AppTab> = emptySet(),
    val nextId: Int = 1,
) {
    val stack: List<PushedPage> get() = stackOf(tab)

    fun stackOf(tab: AppTab): List<PushedPage> = stacks[tab].orEmpty()

    /** Whether a tab shows its list and the chosen page beside each other. The stack is the same either way. */
    fun splits(tab: AppTab): Boolean {
        if (!isWide || account == null) return false
        return when (tab) {
            AppTab.Inbox -> !(AppTab.Inbox in emptyLists && stackOf(AppTab.Inbox).isEmpty())
            AppTab.Games -> {
                val first = stackOf(AppTab.Games).firstOrNull()?.route ?: return false
                first.isOverPage && !(first is Route.Projects && detailOf(AppTab.Games).isEmpty() && AppTab.Games in emptyLists)
            }
            else -> false
        }
    }

    /** The page beside the list and everything on top of it. */
    fun detailOf(tab: AppTab): List<PushedPage> = stackOf(tab).dropWhile { it.route.isList }

    fun listOf(tab: AppTab): List<PushedPage> = stackOf(tab).takeWhile { it.route.isList }

    fun withStack(
        tab: AppTab,
        pages: List<PushedPage>,
    ): ShellPlace = copy(stacks = if (pages.isEmpty()) stacks - tab else stacks + (tab to pages))

    fun encoded(): String = json.encodeToString(serializer(), copy(sheets = sheets.filterNot { it.sheet.isSecret }))

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null when the text comes from a version of the app with other screens. */
        fun decoded(text: String): ShellPlace? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** A list pushed inside the Games tab (Projects or BuildChats) that can split on wide screens. */
internal val Route.isOverPage: Boolean get() = this is Route.Projects || this is Route.BuildChats

/** Another list of the same tab. It takes the place of the list, and not of the page beside it. */
internal val Route.isList: Boolean get() = this is Route.InboxShelf || isOverPage

/** Carries a token or asks for consent. The system must not keep it for later. */
private val Sheet.isSecret: Boolean
    get() = this is Sheet.ResetPassword || this is Sheet.VerifyEmail || this is Sheet.Authorize || this is Sheet.AgentRequest
