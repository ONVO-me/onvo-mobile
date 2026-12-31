package me.onvo.composeApp.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppTab
import me.onvo.navigation.Route

/** The key of the page that stands right beside a list. */
internal val LocalFirstBesideList = compositionLocalOf<String?> { null }

/** Shows the list of a tab and the page chosen from it beside each other, where [splits] says so. */
internal class SplitStrategy(
    private val splits: (AppTab) -> Boolean,
) : SceneStrategy<PageItem> {
    override fun SceneStrategyScope<PageItem>.calculateScene(entries: List<NavEntry<PageItem>>): Scene<PageItem>? {
        val tab = entries.lastOrNull()?.metadata?.get(TAB) as? AppTab ?: return null
        if (!splits(tab)) return null
        val stack = entries.takeLastWhile { it.metadata[TAB] == tab }
        val detail = stack.dropWhile { it.metadata[IS_LIST] == true }
        val list = stack[stack.size - detail.size - 1]
        return SplitScene(tab, list, detail.firstOrNull(), detail.lastOrNull(), entries.dropLast(1))
    }

    companion object {
        private const val TAB = "onvo.tab"
        private const val IS_LIST = "onvo.isList"

        /** What this strategy has to know of an entry. */
        fun describe(item: PageItem): Map<String, Any> =
            mapOf(TAB to AppTab.valueOf(item.key.substringBefore('/')), IS_LIST to (item.route is Route.Root || item.route.isList))
    }
}

/** Equal with the same pages, so that nothing is drawn again without a reason. */
private data class SplitScene(
    val tab: AppTab,
    val list: NavEntry<PageItem>,
    val firstPage: NavEntry<PageItem>?,
    val page: NavEntry<PageItem>?,
    override val previousEntries: List<NavEntry<PageItem>>,
) : Scene<PageItem> {
    override val key: Any = "$tab/split"
    override val entries = listOfNotNull(list, page)
    override val content: @Composable () -> Unit = { Split(tab, list, firstPage, page) }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Split(
    tab: AppTab,
    list: NavEntry<PageItem>,
    firstPage: NavEntry<PageItem>?,
    page: NavEntry<PageItem>?,
) = BoxWithConstraints(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) {
    val width = listWidth(maxWidth, LocalDensity.current.fontScale)
    // Covers grow into a whole screen, not across from one side to the other.
    CompositionLocalProvider(LocalSharedPages provides null) {
        Row(Modifier.fillMaxSize()) {
            AnimatedContent(list, Modifier.width(width).fillMaxHeight(), { swap() }, contentKey = { it.contentKey }) { it.Content() }
            Box(Modifier.width(0.5.dp).fillMaxHeight().background(OnvoTheme.colors.hairline))
            AnimatedContent(page, Modifier.weight(1f).fillMaxHeight(), { swap() }, contentKey = { it?.contentKey }) { shown ->
                CompositionLocalProvider(LocalFirstBesideList provides firstPage?.contentKey?.toString()) {
                    if (shown == null) NothingChosen(tab, list.contentKey.toString()) else shown.Content()
                }
            }
        }
    }
}

private fun swap() = fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade())

/** As wide as a phone, so that rows and cards look the same there. Large text gets more. */
internal fun listWidth(
    window: Dp,
    fontScale: Float,
): Dp = min((window.value * 0.36f).dp.coerceAtLeast(320.dp), if (fontScale > 1.4f) 460.dp else 400.dp)

@Composable
private fun NothingChosen(
    tab: AppTab,
    listKey: String,
) {
    val isInbox = tab == AppTab.Inbox
    val isChats = !isInbox && listKey.contains("BuildChats", ignoreCase = true)
    val title =
        when {
            isInbox -> tr("inbox.list.select")
            isChats -> tr("build.chats.select")
            else -> tr("shell.split.build")
        }
    Message(title, "", icon = if (isInbox || isChats) OnvoIcon.Chats else OnvoIcon.Games)
}
