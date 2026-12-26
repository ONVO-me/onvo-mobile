package me.onvo.testkit.navigation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.BuildSection
import me.onvo.navigation.GamesSection
import me.onvo.navigation.Handover
import me.onvo.navigation.Navigator
import me.onvo.navigation.PushTarget
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason

/** Goes nowhere and remembers where to. For pictures (`LocalNavigator provides FakeNavigator()`) and tests of screens. */
class FakeNavigator(
    isMember: Boolean = true,
) : Navigator {
    val opened = mutableListOf<Any>()
    val presented = mutableListOf<Sheet>()
    val askedToSignIn = mutableListOf<SignInReason>()
    var backs = 0

    override val tab = MutableStateFlow(AppTab.Home)
    override val isMember = MutableStateFlow(isMember)
    override val homeFeed = MutableStateFlow(AppLink.HomeFeed.entries.first())
    override val gamesSection = MutableStateFlow(GamesSection.entries.first())
    override val libraryShelf = MutableStateFlow(AppLink.LibraryShelf.entries.first())
    override val buildSection = MutableStateFlow(BuildSection.entries.first())
    override val projectFilter = MutableStateFlow(AppLink.ProjectFilter.entries.first())
    override val roomGames = Handover<List<String>>()
    override val remix = Handover<String>()
    override val importFile = Handover<String>()
    override val pushedMessage = Handover<PushTarget.Place>()

    override fun open(
        route: Route,
        cover: String?,
    ) {
        opened += route
    }

    override fun open(
        route: Route?,
        tab: AppTab,
    ) {
        this.tab.value = tab
        if (route != null) opened += route
    }

    override fun open(link: AppLink) {
        opened += link
    }

    override fun openUrl(url: String) {
        opened += url
    }

    override fun present(sheet: Sheet) {
        presented += sheet
    }

    override fun dismiss() {
        presented.removeLastOrNull()
    }

    override fun back() {
        backs += 1
    }

    override fun asMember(
        reason: SignInReason,
        action: () -> Unit,
    ) {
        if (isMember.value) action() else askedToSignIn += reason
    }

    override fun show(feed: AppLink.HomeFeed) {
        homeFeed.value = feed
    }

    override fun show(section: GamesSection) {
        gamesSection.value = section
    }

    override fun show(shelf: AppLink.LibraryShelf) {
        libraryShelf.value = shelf
    }

    override fun show(section: BuildSection) {
        buildSection.value = section
    }

    override fun show(filter: AppLink.ProjectFilter) {
        projectFilter.value = filter
    }

    override fun retaps(tab: AppTab): Flow<Unit> = emptyFlow()
}
