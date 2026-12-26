package me.onvo.composeApp.shell

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.Slot

/** Everything the features offer, in the form the shell asks for it. */
internal class Screens(
    features: List<Feature>,
) {
    private val sheets = SheetScope().apply { features.forEach { with(it) { sheets() } } }.entries
    private val tabs: Map<AppTab, @Composable () -> Unit> = features.flatMap { it.tabs.entries }.associate { it.toPair() }
    val slots: Map<Slot, @Composable () -> Unit> = features.flatMap { it.slots.entries }.associate { it.toPair() }

    private val pages: (Route) -> NavEntry<Route> =
        entryProvider(fallback = { route -> NavEntry(route) { MissingPage() } }) {
            entry<Route.Root> { TabRoot(it.tab, tabs[it.tab]) }
            features.forEach { with(it) { this@entryProvider.screens() } }
        }

    fun of(route: Route): NavEntry<Route> = pages(route)

    fun of(sheet: Sheet): SheetScope.Entry? = sheets[sheet::class]
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSharedPages = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The covered lower end of a page [withBar] and without it. */
@Immutable
internal data class PageInsets(
    val withBar: Dp,
    val bare: Dp,
)

internal val LocalPageInsets = compositionLocalOf { PageInsets(0.dp, 0.dp) }
