package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoTheme
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Pictures of what only shows while a finger or a keyboard is at work. */
@OptIn(ExperimentalTestApi::class)
class PartsInUseShots {
    @Test
    fun english() = draw("en", "Maya", "See you in the lobby", listOf("Archive", "Delete"))

    @Test
    fun arabic() = draw("ar", "مايا", "أراك في الردهة", listOf("أرشفة", "حذف"))

    private fun draw(
        language: String,
        name: String,
        words: String,
        actions: List<String>,
    ) = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            OnvoTheme(isDark = true, language = language) {
                Column(
                    Modifier
                        .testTag("page")
                        .width(400.dp)
                        .background(OnvoTheme.colors.canvas)
                        .padding(vertical = 16.dp),
                    Arrangement.spacedBy(20.dp),
                ) {
                    SwipeActions(
                        end =
                            persistentListOf(
                                SwipeAction(actions[1], OnvoIcon.Trash, SwipeTone.Danger) {},
                                SwipeAction(actions[0], OnvoIcon.Archive) {},
                            ),
                        onClick = {},
                    ) { OnvoRow(name, detail = words, icon = OnvoIcon.Chat) }
                    PullToRefresh(isRefreshing = true, onRefresh = {}, Modifier.height(130.dp)) {
                        SkeletonList(2) { SkeletonRow() }
                    }
                    CodeField("123", {}, Modifier.padding(horizontal = 16.dp))
                }
            }
        }
        mainClock.advanceTimeBy(800)
        val isRtl = language == "ar"
        onNodeWithText(name).performTouchInput {
            val from = percentOffset(if (isRtl) 0.3f else 0.8f, 0.5f)
            swipe(from, from.copy(x = from.x + (if (isRtl) 1 else -1) * width * 0.35f), 300)
        }
        mainClock.advanceTimeBy(1200)
        val picture = onNodeWithTag("page").captureToImage().asSkiaBitmap()
        val file = File("build/shots/parts-in-use-$language.png").apply { parentFile.mkdirs() }
        file.writeBytes(checkNotNull(Image.makeFromBitmap(picture).encodeToData(EncodedImageFormat.PNG)).bytes)
    }
}
