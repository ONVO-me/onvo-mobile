package me.onvo.composeApp.shell

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalHasWayBack
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalPageTransition
import me.onvo.navigation.PageTransition
import me.onvo.navigation.Route
import me.onvo.navigation.hidesTabBar

/** One page on a stack. The [key] starts with its tab and is the identity of everything the page remembers. */
@Immutable
internal data class PageItem(
    val key: String,
    val route: Route,
    val cover: String? = null,
)

internal fun ShellPlace.pages(tab: AppTab): List<PageItem> = listOf(PageItem("${tab.name}/root/$visit", Route.Root(tab))) +
    stackOf(tab).map { PageItem("${tab.name}/${it.id}", it.route, it.cover) }

/**
 * The open tab with its stack. The other tabs keep their view models and what their screens
 * remember, but nothing of them is drawn. Below every tab lies Home, so the last step back shows it.
 *
 * @param bottomInset what covers the lower end of a page with the tab bar.
 * @param bareInset the same without the tab bar.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Pages(
    place: ShellPlace,
    screens: Screens,
    onBack: () -> Unit,
    bottomInset: Dp,
    bareInset: Dp,
    modifier: Modifier = Modifier,
) {
    val stacks = AppTab.entries.map { tab -> key(tab) { rememberTab(place.pages(tab), screens) } }
    val home = stacks[AppTab.Home.ordinal]
    val entries = if (place.tab == AppTab.Home) home else home + stacks[place.tab.ordinal]

    val splitTabs =
        remember(place.isWide, place.account, place.emptyLists, place.stacks) {
            AppTab.entries.filterTo(mutableSetOf(), place::splits)
        }
    val split = remember(splitTabs) { SplitStrategy(splitTabs::contains) }

    val reduceMotion = LocalReduceMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val motion = remember(reduceMotion, isRtl) { PageMotion(reduceMotion, isRtl) }
    SharedTransitionLayout(modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) {
        CompositionLocalProvider(
            LocalSharedPages provides this.takeUnless { reduceMotion },
            LocalPageInsets provides PageInsets(bottomInset, bareInset),
        ) {
            NavDisplay(
                entries = entries,
                transitionSpec = { motion.push(this) },
                popTransitionSpec = { motion.pop(this) },
                predictivePopTransitionSpec = { edge -> motion.predictivePop(this, edge) },
                onBack = onBack,
                sceneStrategies = listOf(split, SinglePaneSceneStrategy()),
            )
        }
    }
}

@Composable
private fun rememberTab(
    pages: List<PageItem>,
    screens: Screens,
): List<NavEntry<PageItem>> = rememberDecoratedNavEntries(
    backStack = pages,
    entryDecorators =
        listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
    entryProvider = { item ->
        val screen = screens.of(item.route)
        NavEntry(item, item.key, screen.metadata + SplitStrategy.describe(item)) { PageFrame(it) { screen.Content() } }
    },
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PageFrame(
    item: PageItem,
    content: @Composable () -> Unit,
) {
    val shared = LocalSharedPages.current
    val visibility = LocalNavAnimatedContentScope.current
    val insets = LocalPageInsets.current
    val isFirstBesideList = LocalFirstBesideList.current == item.key
    val transition = remember(shared, visibility, item.cover) { shared?.let { PageTransition(it, visibility, item.cover) } }
    CompositionLocalProvider(
        LocalPageTransition provides transition,
        LocalHasWayBack provides !isFirstBesideList,
        LocalBottomInset provides if (item.route.hidesTabBar) insets.bare else insets.withBar,
    ) {
        Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { content() }
    }
}
