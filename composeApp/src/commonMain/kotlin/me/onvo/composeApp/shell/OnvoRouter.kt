package me.onvo.composeApp.shell

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.GameFocus
import me.onvo.navigation.GamesSection
import me.onvo.navigation.Handover
import me.onvo.navigation.Navigator
import me.onvo.navigation.PushTarget
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.navigation.StoryDraft

/**
 * Where the app is, and the only way to go somewhere else. Links, pushes and other tabs go
 * through here too, so there is one rule for each kind of address.
 *
 * Call it on the main thread.
 *
 * @param links reads an address. Null when it is not one of ours.
 */
class OnvoRouter(
    saved: ShellPlace? = null,
    private val links: (String) -> AppLink? = { null },
) : Navigator {
    private val current = MutableStateFlow(saved ?: ShellPlace())
    val place: StateFlow<ShellPlace> = current.asStateFlow()

    private val member = MutableStateFlow(true)
    override val isMember: StateFlow<Boolean> = member.asStateFlow()

    override val tab = current.view { it.tab }
    override val homeFeed = current.view { it.homeFeed }
    override val gamesSection = current.view { it.gamesSection }
    override val libraryShelf = current.view { it.libraryShelf }
    override val projectFilter = current.view { it.projectFilter }

    override val roomGames = Handover<List<String>>()
    override val remix = Handover<String>()
    override val importFile = Handover<String>()
    override val pushedMessage = Handover<PushTarget.Place>()

    /** Opens an address that is not ours. Set by the shell. */
    var outside: (String) -> Unit = {}

    /** The running game makes room for what opens next. Set by the shell. */
    var makeRoom: () -> Unit = {}

    /** Says whether this handle or ID is the signed-in member's own profile. Set by the shell. */
    var isOwnProfile: (String) -> Boolean = { false }

    /** Opens a personal link of an interactive game in the player. Set by the shell. */
    var personalLink: (PersonalLinkSpot) -> Unit = {}

    /** Checks if the player is already sitting in this room (expanding it instead of re-opening the preview). */
    var expandRoomIfActive: (String) -> Boolean = { false }

    private val retapped = MutableSharedFlow<AppTab>(extraBufferCapacity = 4)
    private var afterSignIn: (() -> Unit)? = null

    /** What arrived before there was a screen to show it on. */
    private var waiting: (() -> Unit)? = null
    val hasWaiting: Boolean get() = waiting != null

    /** While one shell replaces another one, both are there for a moment. */
    private var shells = 0

    override val chosen = current.view { now -> if (now.splits(now.tab)) now.detailOf(now.tab).firstOrNull()?.route else null }

    /** The window has room for two pages, or no longer. */
    fun setWide(isWide: Boolean) = current.update { it.copy(isWide = isWide) }

    // Moving

    private inline fun move(change: (ShellPlace) -> ShellPlace) {
        current.update(change)
        // A guest who changed their mind signs in later without surprises.
        if (!member.value && current.value.sheets.none { it.sheet is Sheet.SignIn }) afterSignIn = null
    }

    /** A tap in the tab bar. On the open tab it goes back to the root, then to the top. */
    fun select(next: AppTab) {
        val now = current.value
        when {
            next != now.tab -> move { it.copy(tab = next, sheets = emptyList()) }
            now.splits(next) -> backToList(now)
            now.stack.isEmpty() -> retapped.tryEmit(next)
            else -> move { it.withStack(next, emptyList()) }
        }
    }

    /** First to the page that was chosen, then to the main list, then to its top. What is open does not hide the list. */
    private fun backToList(now: ShellPlace) {
        val list = now.listOf(now.tab)
        val detail = now.detailOf(now.tab)
        when {
            detail.size > 1 -> move { it.withStack(it.tab, list + detail.first()) }
            list.isNotEmpty() -> move { it.withStack(it.tab, detail) }
            else -> retapped.tryEmit(now.tab)
        }
    }

    override fun tellEmpty(
        tab: AppTab,
        isEmpty: Boolean,
    ) = current.update { it.copy(emptyLists = if (isEmpty) it.emptyLists + tab else it.emptyLists - tab) }

    override fun choose(
        route: Route,
        cover: String?,
    ) {
        val now = current.value
        if (!now.splits(now.tab)) return open(route, cover)
        makeRoom()
        move {
            val list = it.listOf(it.tab)
            // The same page stays, with what is typed there.
            val same = it.detailOf(it.tab).firstOrNull()?.takeIf { page -> page.route == route }
            it
                .withStack(it.tab, list + (same ?: PushedPage(it.nextId, route)))
                .copy(sheets = emptyList(), nextId = it.nextId + 1)
        }
    }

    override fun open(
        route: Route,
        cover: String?,
    ) {
        if (isShowing(route)) return
        makeRoom()
        move { now ->
            if (route.isOverPage && now.tab == AppTab.Games && now.isWide && !now.splits(AppTab.Games)) {
                return@move now
                    .withStack(AppTab.Games, listOf(PushedPage(now.nextId, route)))
                    .copy(sheets = emptyList(), nextId = now.nextId + 1)
            }
            if (route.isList && now.splits(now.tab)) {
                val list = now.listOf(now.tab).filterNot { it.route == route } + PushedPage(now.nextId, route)
                return@move now.withStack(now.tab, list + now.detailOf(now.tab)).copy(sheets = emptyList(), nextId = now.nextId + 1)
            }
            // A second tap while the first push is still on its way.
            if (now.stack.lastOrNull()?.route == route) return@move now.copy(sheets = emptyList())
            now
                .withStack(now.tab, now.stack + PushedPage(now.nextId, route, cover))
                .copy(sheets = emptyList(), nextId = now.nextId + 1)
        }
    }

    /** The page in front is this very profile: on top of the stack, or the own one at the root of the You tab. */
    private fun isShowing(route: Route): Boolean {
        val target = route as? Route.Profile ?: return false
        if (target.section != null || target.asks || target.story != null) return false
        val now = current.value
        val front = now.stack.lastOrNull()?.route as? Route.Profile
        if (front != null) return front.handle.equals(target.handle, ignoreCase = true)
        return now.stack.isEmpty() && now.tab == AppTab.You && isOwnProfile(target.handle)
    }

    override fun open(
        route: Route?,
        tab: AppTab,
    ) = replaceStack(tab, listOfNotNull(route))

    private fun replaceStack(
        tab: AppTab,
        routes: List<Route>,
    ) {
        makeRoom()
        move { now ->
            now
                .withStack(tab, routes.mapIndexed { index, route -> PushedPage(now.nextId + index, route) })
                .copy(tab = tab, sheets = emptyList(), nextId = now.nextId + routes.size)
        }
    }

    override fun present(sheet: Sheet) {
        makeRoom()
        move { now ->
            if (now.sheets.lastOrNull()?.sheet == sheet) return@move now
            // Signing in is asked for once, with the newest reason.
            val below = if (sheet is Sheet.SignIn) now.sheets.filterNot { it.sheet is Sheet.SignIn } else now.sheets
            now.copy(sheets = below + OpenSheet(now.nextId, sheet), nextId = now.nextId + 1)
        }
    }

    override fun dismiss() {
        current.value.sheets
            .lastOrNull()
            ?.let { closed(it.id) }
    }

    /** The sheet with this ID is gone, however that happened. What it had opened goes with it. */
    fun closed(id: Int) {
        val at = current.value.sheets.indexOfFirst { it.id == id }
        if (at < 0) return
        move { it.copy(sheets = it.sheets.take(at)) }
    }

    override fun back() {
        goBack()
    }

    /** False when there is nothing left to go back to, and the app may close. */
    fun goBack(): Boolean {
        val now = current.value
        when {
            now.sheets.isNotEmpty() -> dismiss()
            now.stack.isNotEmpty() -> move { it.withStack(it.tab, it.stack.dropLast(1)) }
            now.tab != AppTab.Home -> move { it.copy(tab = AppTab.Home) }
            else -> return false
        }
        return true
    }

    override fun retaps(tab: AppTab): Flow<Unit> = retapped.filter { it == tab }.map { }

    // Choices inside a tab

    override fun show(feed: AppLink.HomeFeed) = move { it.copy(homeFeed = feed) }

    override fun show(section: GamesSection) = move { it.copy(gamesSection = section) }

    override fun show(shelf: AppLink.LibraryShelf) = move { it.copy(libraryShelf = shelf) }

    override fun show(filter: AppLink.ProjectFilter) = move { it.copy(projectFilter = filter) }

    // Members and guests

    override fun asMember(
        reason: SignInReason,
        action: () -> Unit,
    ) {
        if (member.value) return action()
        afterSignIn = action
        // Over a story or a room it stacks up, and signing in leads back there.
        present(Sheet.SignIn(reason))
    }

    /**
     * Tells who uses the app. Null is a guest. A guest who became a member stays where they were,
     * and what they wanted to do happens now. After any other change nothing of the last account
     * may stay on screen.
     */
    fun setAccount(id: String?) {
        val last = current.value.account
        if (last != null && last != id) reset()
        member.value = id != null
        current.update { it.copy(account = id) }
        if (id == null) return
        val action = afterSignIn
        afterSignIn = null
        // The sheet has to be gone first, because the action may open another one.
        current.update { now -> now.copy(sheets = now.sheets.takeWhile { it.sheet !is Sheet.SignIn }) }
        action?.invoke()
    }

    /** A link that waits stays: it is not about the login that turned out to be over. */
    private fun reset() {
        // The IDs go on, so that no page of the next account finds the state of an old one.
        current.update { ShellPlace(visit = it.visit + 1, nextId = it.nextId, isWide = it.isWide) }
        afterSignIn = null
        roomGames.take()
        remix.take()
        importFile.take()
        pushedMessage.take()
    }

    // Links

    /** A link from outside the app. It waits until there is a shell to show it in. */
    fun receive(link: AppLink) = arrive { open(link) }

    /** Something to post that another app shared. */
    fun receive(draft: ComposeDraft) = arrive { asMember(SignInReason.Post) { presentAlone(Sheet.Compose(draft)) } }

    fun receiveNewRoom() = arrive { asMember(SignInReason.Host) { presentAlone(Sheet.CreateRoom()) } }

    private fun arrive(arrival: () -> Unit) {
        if (shells == 0) waiting = arrival else arrival()
    }

    /** The shell is on screen, for a member or a guest. */
    fun ready() {
        shells += 1
        val arrival = waiting ?: return
        waiting = null
        arrival()
    }

    fun notReady() {
        shells = (shells - 1).coerceAtLeast(0)
    }

    override fun openUrl(url: String) {
        val link = links(url)
        if (link != null) follow(link) else outside(url)
    }

    /** What is no single page goes to its place as always. */
    private fun follow(link: AppLink) {
        when (link) {
            is AppLink.Thread -> open(Route.Thread(link.post, link.message))
            is AppLink.Profile -> open(Route.Profile(link.handle, link.section))
            is AppLink.Ask -> open(Route.Profile(link.handle, asks = true))
            is AppLink.FeedCategory -> open(Route.Category(link.slug))
            is AppLink.Game -> open(Route.Game(link.id))
            is AppLink.GameReplies -> open(Route.GameReplies(link.id, link.comment))
            is AppLink.Play -> open(Route.Game(link.id, GameFocus.Play))
            is AppLink.PersonalLink -> personalLink(PersonalLinkSpot(link.game, link.id))
            is AppLink.Rooms -> link.games.singleOrNull()?.let { open(Route.Rooms(it)) } ?: open(link)
            else -> open(link)
        }
    }

    override fun open(link: AppLink) {
        when (link) {
            is AppLink.Home -> {
                show(link.feed)
                open(null, AppTab.Home)
            }
            is AppLink.Thread -> open(Route.Thread(link.post, link.message), AppTab.Home)
            is AppLink.Story -> presentAlone(Sheet.Story(link.id, owner = link.owner, panel = link.panel))
            is AppLink.Profile -> open(Route.Profile(link.handle, link.section), AppTab.Home)
            is AppLink.Ask -> open(Route.Profile(link.handle, asks = true), AppTab.Home)
            is AppLink.FeedCategory -> open(Route.Category(link.slug), AppTab.Home)
            AppLink.Bookmarks -> asMember(SignInReason.Bookmarks) { open(Route.Bookmarks, AppTab.You) }
            AppLink.Notifications -> asMember(SignInReason.Notifications) { open(Route.Notifications, AppTab.Home) }

            is AppLink.Store -> {
                show(GamesSection.Store)
                if (link.category == "interactive") {
                    open(Route.InteractiveGames, AppTab.Games)
                } else {
                    open(link.category?.let { Route.Genre(it) }, AppTab.Games)
                }
            }
            is AppLink.Game -> open(Route.Game(link.id), AppTab.Games)
            // The way back from the replies leads to their game.
            is AppLink.GameReplies ->
                replaceStack(AppTab.Games, listOf(Route.Game(link.id), Route.GameReplies(link.id, link.comment)))
            is AppLink.Play -> open(Route.Game(link.id, GameFocus.Play), AppTab.Games)
            is AppLink.PersonalLink -> personalLink(PersonalLinkSpot(link.game, link.id))
            is AppLink.Preview -> openProject(Route.Project(link.game, version = link.version))
            // Behind the sheet stays whatever the person was doing. If already in this room, bring it back.
            is AppLink.Room ->
                if (!expandRoomIfActive(link.id)) {
                    presentAlone(Sheet.RoomPreview(link.game, link.id))
                }
            is AppLink.Rooms -> {
                show(GamesSection.Rooms)
                roomGames.put(link.games.takeIf { it.size > 1 })
                open(Route.Rooms(link.games.singleOrNull()), AppTab.Games)
            }
            is AppLink.CreateRoom -> asMember(SignInReason.Host) { presentAlone(Sheet.CreateRoom(link.game)) }
            is AppLink.Library ->
                asMember(SignInReason.Library) {
                    show(GamesSection.Library)
                    show(link.shelf)
                    open(Route.Library(link.shelf), AppTab.Games)
                }

            AppLink.Build -> open(Route.Create, AppTab.Games)
            is AppLink.Remix -> asMember(SignInReason.Build) { presentAlone(Sheet.Remix(link.game)) }
            is AppLink.Projects ->
                asMember(SignInReason.Build) {
                    show(link.filter)
                    open(Route.Projects, AppTab.Games)
                }
            is AppLink.Project -> openProject(Route.Project(link.id, link.section))

            AppLink.Inbox -> inbox(null)
            is AppLink.Shelf -> inbox(Route.InboxShelf(link.shelf))
            is AppLink.Direct -> inbox(Route.Direct(link.handle))
            is AppLink.Group -> inbox(Route.Group(link.id))
            is AppLink.Question -> inbox(Route.Question(link.id))

            AppLink.MyLink -> asMember(SignInReason.Profile) { presentAlone(Sheet.MyLink) }
            is AppLink.NewPost -> asMember(SignInReason.Post) { presentAlone(Sheet.Compose(ComposeDraft(text = link.words))) }
            AppLink.NewStory -> asMember(SignInReason.Post) { presentAlone(Sheet.ComposeStory(StoryDraft())) }
            AppLink.Looks -> asMember(SignInReason.Profile) { open(null, AppTab.Link) }
            AppLink.Ring -> asMember(SignInReason.Profile) { presentAlone(Sheet.StoryRing()) }
            is AppLink.Settings -> asMember(SignInReason.Settings) { open(Route.Settings(link.section), AppTab.You) }
            is AppLink.Membership -> asMember(SignInReason.Plans) { presentAlone(Sheet.Membership(link.plan)) }
            AppLink.SignIn -> asMember(SignInReason.General) {}
            is AppLink.ResetPassword -> presentAlone(Sheet.ResetPassword(link.token))
            is AppLink.VerifyEmail -> presentAlone(Sheet.VerifyEmail(link.token))
            is AppLink.AgentRequest -> asMember(SignInReason.Approve) { presentAlone(Sheet.AgentRequest(link.id)) }
            is AppLink.Authorize -> asMember(SignInReason.Approve) { presentAlone(Sheet.Authorize(link.url)) }
            is AppLink.Page -> presentAlone(Sheet.Page(link.url))
        }
    }

    /** What a link opens is not a step deeper into the sheet that happened to be open. */
    private fun presentAlone(sheet: Sheet) {
        move { it.copy(sheets = emptyList()) }
        present(sheet)
    }

    private fun openProject(project: Route.Project) = asMember(SignInReason.Build) {
        replaceStack(AppTab.Games, listOf(Route.Projects, project))
    }

    private fun inbox(route: Route?) = asMember(SignInReason.Messages) { open(route, AppTab.Inbox) }
}
