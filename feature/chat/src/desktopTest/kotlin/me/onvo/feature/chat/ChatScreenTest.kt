package me.onvo.feature.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.MessageAction
import me.onvo.feature.chat.composer.Composer

@OptIn(ExperimentalTestApi::class)
class ChatScreenTest {
    private val sample = SampleChats("en")
    private var state by mutableStateOf(sample.long(60).shown())
    private val intents = mutableListOf<ChatIntent>()

    private fun chat(test: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(824f, 1600f), Density(2f)) {
        val composer = Composer(ChatID.Direct(OTHER), FakeOutbox(), CoroutineScope(Dispatchers.Unconfined), "https://onvo.test") { null }
        setContent {
            OnvoTheme(isDark = true, language = "en") {
                ChatScreen(state, composer, composer.state.value, "https://onvo.test", null, true, { false }, NoOutside, { intents += it })
            }
        }
        waitForIdle()
        test()
    }

    private fun arrive(
        count: Int,
        from: String = OTHER,
    ) {
        val thread = checkNotNull(state.thread)
        val more =
            (1..count).map {
                line(
                    message(
                        "new$it",
                        from = from,
                        body = "Fresh $it",
                        at =
                            thread.lines
                                .last()
                                .message.createdAt,
                        seen = false,
                    ),
                )
            }
        state = thread.copy(lines = (thread.lines + more).toImmutableList()).shown()
    }

    @Test
    fun itOpensAtTheNewestMessageAndFollowsNewOnes() = chat {
        bubble("Message number 60").assertIsDisplayed()
        assertTrue(ChatIntent.Reading(true) in intents)
        arrive(1)
        waitForIdle()
        bubble("Fresh 1").assertIsDisplayed()
    }

    @Test
    fun nothingMovesForSomebodyWhoReadsFurtherUp() = chat {
        repeat(3) { onRoot().performTouchInput { swipeDown() } }
        waitForIdle()
        assertEquals(ChatIntent.Reading(false), intents.last { it is ChatIntent.Reading })
        val before = visibleNumbers()
        arrive(3)
        waitForIdle()
        assertEquals(before, visibleNumbers())
        onNodeWithContentDescription("3 new messages").assertIsDisplayed().performClick()
        waitForIdle()
        bubble("Fresh 3").assertIsDisplayed()
    }

    @Test
    fun itOpensAtTheFirstUnreadMessage() {
        val thread = sample.long(60)
        state = thread.shown(unread = "m20")
        chat {
            onNodeWithText("New messages").assertIsDisplayed()
            bubble("Message number 20").assertIsDisplayed()
        }
    }

    @Test
    fun holdingAMessageOpensItsMenu() = chat {
        bubble("Message number 59").performTouchInput { down(center) }
        mainClock.advanceTimeBy(700)
        bubble("Message number 59").performTouchInput { up() }
        waitForIdle()
        onNodeWithText("Reply").assertIsDisplayed().performClick()
        waitForIdle()
        val act = intents.filterIsInstance<ChatIntent.Act>().single()
        assertEquals("m59", act.line.id)
        assertEquals(MessageAction.Reply, act.action)
    }

    @Test
    fun pullingAMessageAnswersIt() = chat {
        bubble("Message number 59").performTouchInput {
            down(center)
            repeat(12) {
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(16f, 0f),
                )
            }
            up()
        }
        waitForIdle()
        assertEquals(MessageAction.Reply, intents.filterIsInstance<ChatIntent.Act>().single().action)
    }

    @Test
    fun aShortPullDoesNothing() = chat {
        bubble("Message number 59").performTouchInput {
            down(center)
            repeat(5) {
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(12f, 0f),
                )
            }
            up()
        }
        waitForIdle()
        assertTrue(intents.none { it is ChatIntent.Act })
    }

    /** A message is one element for TalkBack, so its words are in the description (exclude live-region announcements). */
    private fun SkikoComposeUiTest.bubble(text: String) =
        onNode(hasContentDescription(text, substring = true) and SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))

    private fun SkikoComposeUiTest.visibleNumbers() = (1..60).filter { number ->
        runCatching { onNodeWithContentDescription("Message number $number,", substring = true).assertIsDisplayed() }.isSuccess
    }
}
