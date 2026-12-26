package me.onvo.design.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.core.format.OnvoFormat
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.ContentText
import me.onvo.design.theme.OnvoTheme

@OptIn(ExperimentalTestApi::class)
class PartsBehaviorTest {
    private fun show(
        language: String = "en",
        content: @Composable () -> Unit,
    ): @Composable () -> Unit = { OnvoTheme(isDark = true, language = language, content = content) }

    @Test
    fun `a switch row is one switch`() = runComposeUiTest {
        var isOn by mutableStateOf(false)
        setContent(show { ToggleRow("Private account", isOn, { isOn = it }, detail = "Only friends") })
        onNodeWithText("Private account").assertIsOff().assertHeightIsAtLeast(48.dp).performClick()
        onNodeWithText("Only friends").assertIsOn()
    }

    @Test
    fun `a row that is busy ignores taps`() = runComposeUiTest {
        var taps = 0
        setContent(show { ActionRow("Export", { taps++ }, isLoading = true) })
        onNodeWithText("Export").assertIsNotEnabled().performClick()
        runOnIdle { assertEquals(0, taps) }
    }

    @Test
    fun `the chosen option is marked and a tap chooses another`() = runComposeUiTest {
        var chosen by mutableStateOf("store")
        val choices = persistentListOf(Choice("store", "Store"), Choice("rooms", "Rooms", count = 120))
        setContent(show { SegmentedPills(chosen, choices, { chosen = it }) })
        onNodeWithText("Store").assertIsSelected()
        onNodeWithText(OnvoFormat.leftToRight("99+")).performClick()
        onNodeWithText("Rooms").assertIsSelected()
    }

    @Test
    fun `stars can be tapped, slid and cleared`() = runComposeUiTest {
        var rating by mutableStateOf<Int?>(null)
        setContent(show { RatingInput(rating, { rating = it }, Modifier.testTag("stars")) })
        val stars = onNodeWithTag("stars")
        stars.performTouchInput {
            down(percentOffset(0.7f, 0.5f))
            up()
        }
        runOnIdle { assertEquals(4, rating) }
        stars.performTouchInput { swipe(percentOffset(0.1f, 0.5f), percentOffset(0.99f, 0.5f)) }
        runOnIdle { assertEquals(5, rating) }
        stars.performTouchInput {
            down(percentOffset(0.95f, 0.5f))
            up()
        }
        runOnIdle { assertNull(rating) }
        stars.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        runOnIdle { assertEquals(2, rating) }
    }

    @Test
    fun `the first star is on the right in Arabic`() = runComposeUiTest {
        var rating by mutableStateOf<Int?>(null)
        setContent(show("ar") { RatingInput(rating, { rating = it }, Modifier.testTag("stars")) })
        onNodeWithTag("stars").performTouchInput {
            down(percentOffset(0.95f, 0.5f))
            up()
        }
        runOnIdle { assertEquals(1, rating) }
    }

    @Test
    fun `swiping a row shows its actions and TalkBack has them too`() = runComposeUiTest {
        var opened = 0
        var deleted = 0
        setContent(
            show {
                SwipeActions(
                    Modifier.testTag("row").width(400.dp),
                    end = persistentListOf(SwipeAction("Delete", OnvoIcon.Trash, SwipeTone.Danger) { deleted++ }),
                    onClick = { opened++ },
                ) { OnvoRow("Maya") }
            },
        )
        val row = onNodeWithText("Maya", useUnmergedTree = false)
        val actions =
            row
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.CustomActions)
                .orEmpty()
        assertEquals(listOf("Delete"), actions.map { it.label })
        runOnIdle { actions.first().action() }
        assertEquals(1, deleted)
        row.performTouchInput { swipeLeft(startX = 380f, endX = 260f) }
        waitForIdle()
        onNodeWithTag("row").performTouchInput { click(percentOffset(0.95f, 0.5f)) }
        runOnIdle { assertEquals(2, deleted) }
        // Closed again, so a tap opens the row.
        waitForIdle()
        row.performClick()
        runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun `in Arabic a row follows the finger to the right and shows its actions on the left`() = runComposeUiTest {
        var deleted = 0
        setContent(
            show("ar") {
                SwipeActions(
                    Modifier.testTag("row").width(400.dp),
                    end = persistentListOf(SwipeAction("حذف", OnvoIcon.Trash, SwipeTone.Danger) { deleted++ }),
                    onClick = {},
                ) { OnvoRow("مايا") }
            },
        )
        val before = onNodeWithText("مايا").getUnclippedBoundsInRoot().left
        onNodeWithText("مايا").performTouchInput { swipeRight(startX = 20f, endX = 140f) }
        waitForIdle()
        assertTrue(onNodeWithText("مايا").getUnclippedBoundsInRoot().left > before + 60.dp)
        onNodeWithTag("row").performTouchInput { click(percentOffset(0.05f, 0.5f)) }
        runOnIdle { assertEquals(1, deleted) }
    }

    @Test
    fun `a long swipe runs the outer action`() = runComposeUiTest {
        var archived = 0
        setContent(
            show {
                SwipeActions(
                    Modifier.width(400.dp),
                    end = persistentListOf(SwipeAction("Archive", OnvoIcon.Archive) { archived++ }),
                    allowsFullSwipe = true,
                    onClick = {},
                ) { OnvoRow("Maya") }
            },
        )
        onNodeWithText("Maya").performTouchInput { swipeLeft(startX = 390f, endX = 20f) }
        runOnIdle { assertEquals(1, archived) }
    }

    @Test
    fun `a complete code is sent once`() = runComposeUiTest {
        var code by mutableStateOf("")
        val sent = mutableListOf<String>()
        setContent(show { CodeField(code, { code = it }, onComplete = { sent += it }) })
        val field = onNodeWithContentDescription("Code, 6 digits")
        field.performTextInput("123 4")
        runOnIdle { assertEquals("1234", code) }
        field.performTextInput("567")
        runOnIdle {
            assertEquals("123456", code)
            assertEquals(listOf("123456"), sent)
        }
    }

    @Test
    fun `a field shows letters before its owner answers and takes over what the owner says`() = runComposeUiTest {
        var text by mutableStateOf("")
        val told = mutableListOf<String>()
        setContent(show { OnvoTextField("Name", text, { told += it }) })
        onNodeWithContentDescription("Name").performTextInput("Maya")
        onNodeWithText("Maya").assertIsDisplayed()
        runOnIdle { text = "maya" }
        onNodeWithText("maya").assertIsDisplayed()
        assertEquals(listOf("Maya"), told)
    }

    @Test
    fun `the keyboard sends only when there is something to send`() = runComposeUiTest {
        var text by mutableStateOf("  ")
        var sent = 0
        setContent(show { GrowingTextField(text, { text = it }, "Message", onSend = { sent++ }) })
        val field = onNodeWithContentDescription("Message")
        field.performImeAction()
        runOnIdle { assertEquals(0, sent) }
        field.performTextInput("hi")
        field.performImeAction()
        runOnIdle { assertEquals(1, sent) }
    }

    @Test
    fun `an error reads differently without a connection`() = runComposeUiTest {
        var isOnline by mutableStateOf(true)
        setContent(
            show {
                CompositionLocalProvider(
                    LocalIsOnline provides isOnline,
                ) { ErrorState(AppError.Network.NoConnection(), onRetry = {}) }
            },
        )
        onNodeWithText("Couldn’t reach ONVO").assertIsDisplayed()
        runOnIdle { isOnline = false }
        onNodeWithText("You’re offline").assertIsDisplayed()
        onNodeWithText("Try again").assertIsDisplayed()
    }

    @Test
    fun `a page that is gone has no retry`() = runComposeUiTest {
        setContent(show { ErrorState(AppError.Network.ClientError(404), onRetry = {}) })
        onNodeWithText("Not here anymore").assertIsDisplayed()
        onAllNodesWithText("Try again").assertCountEquals(0)
    }

    @Test
    fun `long texts open and close, short ones have no button`() = runComposeUiTest {
        var text by mutableStateOf("Short enough for two lines, surely.")
        setContent(show { ContentText(text, Modifier.width(300.dp).testTag("text"), maxLines = 2, isExpandable = true) })
        onNodeWithText("Show more").assertDoesNotShow()
        runOnIdle { text = "Many words about a game. ".repeat(20) }
        val cut = onNodeWithTag("text").fetchSemanticsNode().size.height
        onNodeWithText("Show more").performClick()
        onNodeWithText("Show less").assertIsDisplayed()
        assert(onNodeWithTag("text").fetchSemanticsNode().size.height > cut * 2)
    }

    @Test
    fun `a stepper stays inside its range`() = runComposeUiTest {
        var value by mutableStateOf(7)
        setContent(show { Stepper(value, { value = it }, 1..8, "Players") })
        val stepper = onNodeWithContentDescription("Players")
        assertEquals("7", stepper.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        stepper.performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        runOnIdle { assertEquals(8, value) }
    }

    @Test
    fun `clearing a field does not wait for its owner`() = runComposeUiTest {
        val told = mutableListOf<String>()
        setContent(show { SearchField("moss", { told += it }, "Search games") })
        onNodeWithContentDescription("Clear text").performClick()
        assertEquals(listOf(""), told)
        onAllNodesWithText("moss").assertCountEquals(0)
    }

    @Test
    fun `searching a country keeps the keyboard and finds it`() = runComposeUiTest {
        var picked: String? = null
        setContent(show { CountryPicker("SA", { picked = it }, Modifier.height(600.dp)) })
        val search = onNodeWithContentDescription("Search countries")
        search.performClick()
        search.performTextInput("ger")
        waitForIdle()
        search.assertIsFocused()
        onNodeWithText("Germany").performClick()
        runOnIdle { assertEquals("DE", picked) }
    }

    @Test
    fun `a wheel follows when its items change under the same index`() = runComposeUiTest {
        var minutes by mutableStateOf(10 * 60 + 22)
        setContent(show { TimePicker(minutes, { minutes = it }, is24Hour = true) })
        val wheel = onNodeWithContentDescription("Minute")
        // 22 stands after 20, and so does 25 once 22 is gone.
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        runOnIdle { assertEquals(10 * 60 + 25, minutes) }
        assertEquals("25", wheel.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        waitForIdle()
        // Settling on the row in the middle must not change the time that was chosen.
        wheel.performTouchInput { swipeUp(startY = centerY, endY = centerY - 2) }
        runOnIdle { assertEquals(10 * 60 + 25, minutes) }
    }
}

@OptIn(ExperimentalTestApi::class)
private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotShow() {
    assertEquals(false, runCatching { assertIsDisplayed() }.isSuccess)
}
