package me.onvo.design.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoTheme
import org.junit.Rule

class ControlsBehaviourTest {
    @get:Rule
    val rule = createComposeRule()

    private val tabs = listOf("Home", "Games", "Build", "Inbox", "You").map { TabItem(it, OnvoIcon.Home) }

    @Test
    fun `a sheet covers the page, closes by itself and gives the page back`() {
        var isOpen by mutableStateOf(true)
        rule.setContent {
            OnvoTheme {
                OnvoSheetHost {
                    Text("Page")
                    if (isOpen) OnvoSheet({ isOpen = false }) { SheetHeader("Sheet") }
                }
            }
        }
        rule.onNodeWithText("Sheet").assertExists()
        // TalkBack does not reach what lies behind.
        rule.onNodeWithText("Page").assertDoesNotExist()
        rule.onNodeWithText("Sheet").performTouchInput { swipeDown(startY = centerY, endY = centerY + 900f, durationMillis = 120) }
        rule.waitForIdle()
        assertTrue(!isOpen)
        rule.onNodeWithText("Sheet").assertDoesNotExist()
        rule.onNodeWithText("Page").assertExists()
    }

    @Test
    fun `a sheet comes back when its owner keeps it`() {
        var asked = 0
        rule.setContent {
            OnvoTheme { OnvoSheetHost { OnvoSheet({ asked++ }) { SheetHeader("Unsaved") } } }
        }
        val before = rule.onNodeWithText("Unsaved").fetchSemanticsNode().positionInRoot
        rule.onNodeWithText("Unsaved").performTouchInput { swipeDown(startY = centerY, endY = centerY + 900f, durationMillis = 120) }
        rule.waitForIdle()
        assertEquals(1, asked)
        assertEquals(
            before.y,
            rule
                .onNodeWithText("Unsaved")
                .fetchSemanticsNode()
                .positionInRoot.y,
            1f,
        )
    }

    @Test
    fun `a dialog closes before it acts`() {
        val calls = mutableListOf<String>()
        rule.setContent {
            OnvoTheme { OnvoSheetHost { ConfirmDialog("Delete?", null, "Delete", { calls += "yes" }, { calls += "closed" }) } }
        }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("closed", "yes"), calls)
    }

    @Test
    fun `a menu runs its entry once and leaves`() {
        var isOpen by mutableStateOf(true)
        var picked = 0
        rule.setContent {
            OnvoTheme {
                OnvoSheetHost {
                    Box(Modifier.size(48.dp)) { OnvoMenu(isOpen, { isOpen = false }, listOf(MenuEntry("Copy link") { picked++ })) }
                }
            }
        }
        rule.onNodeWithText("Copy link").performClick()
        rule.waitForIdle()
        assertEquals(1, picked)
        rule.onNodeWithText("Copy link").assertDoesNotExist()
    }

    @Test
    fun `a long press opens the menu and is not a tap`() {
        var taps = 0
        rule.setContent {
            OnvoTheme {
                OnvoSheetHost {
                    Box(
                        Modifier
                            .testTag("card")
                            .size(200.dp)
                            .contextMenu(listOf(MenuEntry("Report") {}))
                            .pressable({ taps++ }),
                    )
                }
            }
        }
        rule.onNodeWithTag("card").performTouchInput { longClick() }
        rule.onNodeWithText("Report").assertExists()
        assertEquals(0, taps)
    }

    @Test
    fun `tabs are selected by tap and by dragging the lens`() {
        rule.setContent {
            OnvoTheme {
                var selected by remember { mutableIntStateOf(0) }
                Box(Modifier.fillMaxSize()) {
                    GlassTabBar(tabs, selected, { selected = it }, Modifier.testTag("bar").align(Alignment.BottomCenter))
                }
            }
        }
        rule.onNodeWithContentDescription("Games").performClick()
        rule.onNodeWithContentDescription("Games").assertIsSelected()
        rule.onNodeWithTag("bar").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            for (step in 3..9) moveTo(Offset(width * step / 10f, height / 2f))
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("You").assertIsSelected()
    }

    @Test
    fun `a loading button ignores taps`() {
        var taps = 0
        rule.setContent { OnvoTheme { OnvoButton("Save", { taps++ }, isLoading = true) } }
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Save").performTouchInput { click() }
        assertEquals(0, taps)
    }

    @Test
    fun `a message is swiped away`() {
        val toasts = ToastCenter()
        rule.mainClock.autoAdvance = false
        rule.setContent { OnvoTheme { OnvoSheetHost(toasts = toasts) {} } }
        rule.runOnIdle { toasts.info("Saved") }
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Saved").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f, durationMillis = 100) }
        rule.mainClock.advanceTimeBy(800)
        assertEquals(null, toasts.current)
    }

    @Test
    fun `a tall sheet entrance is not frozen by focus bring-into-view pre-scroll`() {
        lateinit var state: SheetState
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val scope = rememberCoroutineScope()
            state = remember { SheetState(scope, SheetStyle.Tall, reduceMotion = false) }
        }
        rule.runOnIdle { state.onSheet(2000f) }
        rule.mainClock.advanceTimeBy(80)
        assertTrue(state.translation > 0f, "Expected entrance animation to still be in flight")

        // Simulate Compose TextField focus bring-into-view dispatching UserInput pre-scroll mid-entrance.
        var consumed = Offset.Zero
        rule.runOnIdle {
            consumed = state.nestedScroll.onPreScroll(Offset(0f, -150f), NestedScrollSource.UserInput)
        }
        assertEquals(Offset.Zero, consumed)

        rule.mainClock.advanceTimeBy(1200)
        assertEquals(0f, state.translation, 0.5f)

        // User-initiated pull-down followed by push-up still works once entrance settles.
        var pulled = Offset.Zero
        var pushed = Offset.Zero
        rule.runOnIdle {
            pulled = state.nestedScroll.onPostScroll(Offset.Zero, Offset(0f, 180f), NestedScrollSource.UserInput)
        }
        rule.mainClock.advanceTimeBy(16)
        assertTrue(pulled.y > 0f && state.translation > 0f)
        rule.runOnIdle {
            pushed = state.nestedScroll.onPreScroll(Offset(0f, -80f), NestedScrollSource.UserInput)
        }
        rule.mainClock.advanceTimeBy(16)
        assertTrue(pushed.y < 0f)
    }
}
