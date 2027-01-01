@file:OptIn(ExperimentalTestApi::class)

package me.onvo.composeApp.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.play.PlayStage
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.LocalSlots
import me.onvo.navigation.Route

class AppShellTest {
    private val feature = FakeFeature()
    private var status by mutableStateOf(ShellStatus())

    private fun run(
        account: String? = "1",
        width: Int = 412,
        height: Int = 915,
        fontScale: Float = 1f,
        test: ComposeUiTest.(OnvoRouter) -> Unit,
    ) = runDesktopComposeUiTest(width, height) {
        Strings.setLanguage("en")
        val router = OnvoRouter { AppLink.Game("game-4") }.apply { setAccount(account) }
        val screens = Screens(listOf(feature))
        setContent {
            OnvoTheme(isDark = true, language = "en") {
                CompositionLocalProvider(
                    LocalNavigator provides router,
                    LocalSlots provides screens.slots,
                    LocalDensity provides Density(1f, fontScale),
                ) {
                    OnvoSheetHost(toasts = ToastCenter()) { AppShell(router, screens, status) }
                }
            }
        }
        test(router)
    }

    private fun ComposeUiTest.tab(name: String) = onNode(
        isSelectable() and
            SemanticsMatcher("is the tab $name") { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true ||
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
            },
    )

    @Test
    fun aTabKeepsWhatWasDoneInIt() = run {
        onNodeWithText("Home taps 0").performClick()
        onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        tab("Games").performClick()
        onNodeWithText("Games taps 0").assertIsDisplayed()
        tab("Games").assertIsSelected()
        waitForIdle()
        assertEquals(listOf("root Games"), feature.shown)
        tab("Home").performClick()
        // The place in the list is still there, and a second tap leads back to its top.
        onNodeWithText("Game 5").assertIsDisplayed()
        tab("Home").performClick()
        onNodeWithText("Home taps 1").assertIsDisplayed()
    }

    @Test
    fun backGoesThroughThePagesThenHomeThenOut() = run { router ->
        tab("Games").performClick()
        onNodeWithText("Game 0").performClick()
        onNodeWithText("The end of game-0").assertIsDisplayed()
        runOnIdle { router.back() }
        onNodeWithText("Games taps 0").assertIsDisplayed()
        runOnIdle { router.back() }
        onNodeWithText("Home taps 0").assertIsDisplayed()
        waitForIdle()
        assertEquals(listOf("root Home"), feature.shown)
    }

    @Test
    fun aGuestSignsInAndTheTapGoesOn() = run(account = null) { router ->
        tab("Inbox").performClick()
        onAllNodesWithText("Inbox root").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        tab("Home").performClick()
        onNodeWithText("Host").performClick()
        onNodeWithText("Sign in for Host").assertIsDisplayed()
        runOnIdle { router.setAccount("1") }
        onNodeWithText("A new room").assertIsDisplayed()
        assertTrue(onAllNodesWithText("Sign in for Host").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aLinkClosesTheSheetAndOpensItsPage() = run { router ->
        onNodeWithText("Host").performClick()
        onNodeWithText("A new room").assertIsDisplayed()
        runOnIdle { router.openUrl("https://onvo.me/games/game-4") }
        onNodeWithText("The end of game-4").assertIsDisplayed()
        assertTrue(onAllNodesWithText("A new room").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun anotherAccountStartsFresh() = run { router ->
        onNodeWithText("Home taps 0").performClick()
        runOnIdle { router.setAccount("2") }
        onNodeWithText("Home taps 0").assertIsDisplayed()
    }

    @Test
    fun aChatHidesTheBarAndAGameShowsItsCapsule() = run { router ->
        status = ShellStatus(counts = AccountCounts(unreadMessages = 3), stage = PlayStage.Minimized)
        onNodeWithText("Mosslight is paused").assertIsDisplayed()
        runOnIdle { router.open(Route.Direct("sam")) }
        waitForIdle()
        assertTrue(onAllNodes(isSelectable()).fetchSemanticsNodes().isEmpty())
        runOnIdle { router.back() }
        tab("Inbox").assertIsDisplayed()
    }

    @Test
    fun largeTextInTheCapsuleCoversNothing() = run(fontScale = 2.6f) {
        status = ShellStatus(stage = PlayStage.Minimized)
        onNode(hasScrollToIndexAction()).performScrollToIndex(14).performTouchInput { swipeUp() }
        waitForIdle()
        val capsule = onNodeWithText("Mosslight is paused").fetchSemanticsNode().boundsInRoot
        assertTrue(onNodeWithText("Game 11").fetchSemanticsNode().boundsInRoot.bottom <= capsule.top)
    }

    @Test
    fun aTabletShowsTheChatBesideTheInbox() = run(width = 1180, height = 820) { router ->
        tab("Inbox").performClick()
        onNodeWithText(Strings.text("inbox.list.select")).assertIsDisplayed()
        onNodeWithText("Chat with sam").performClick()
        onNodeWithText("Messages").assertIsDisplayed()
        // The list is still there, and the page beside it has nothing to go back to.
        onNodeWithText("Inbox taps 0").assertIsDisplayed()
        assertTrue(onAllNodesWithContentDescription(Strings.text("common.back")).fetchSemanticsNodes().isEmpty())
        runOnIdle { router.open(Route.Game("game-1")) }
        onNodeWithText("The end of game-1").assertIsDisplayed()
        onNodeWithText("Inbox taps 0").assertIsDisplayed()
        onNodeWithContentDescription(Strings.text("common.back")).performClick()
        onNodeWithText("Messages").assertIsDisplayed()
    }

    @Test
    fun aWideWindowHasARail() = run(width = 1180, height = 820) { router ->
        assertEquals(AppTab.entries.size, onAllNodes(isSelectable()).fetchSemanticsNodes().size)
        tab("Games").performClick()
        onNodeWithText("Games taps 0").assertIsDisplayed()
        assertEquals(AppTab.Games, router.tab.value)
        // Below the rail there is nothing to press by accident.
        assertTrue(
            onAllNodesWithText("Games")
                .onFirst()
                .fetchSemanticsNode()
                .boundsInRoot.right < 120f,
        )
    }

    @Test
    fun aPhoneInLandscapeKeepsBottomTabBar() = run(width = 915, height = 412) { router ->
        // A phone briefly in landscape (e.g. exiting a landscape game) has height < 480dp
        // and must keep the bottom tab bar rather than moving navigation to a side rail.
        assertEquals(AppTab.entries.size, onAllNodes(isSelectable()).fetchSemanticsNodes().size)
        val gamesBounds =
            onAllNodesWithText("Games")
                .onFirst()
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue(gamesBounds.top > 250f, "Expected bottom tab bar on phone landscape, got top=${gamesBounds.top}")
        assertTrue(gamesBounds.left > 120f, "Expected horizontal bottom bar, not left side rail, got left=${gamesBounds.left}")
    }
}
