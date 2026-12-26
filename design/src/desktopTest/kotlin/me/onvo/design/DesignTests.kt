package me.onvo.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import me.onvo.design.brand.SocialBrand
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.LocalHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.icons.hasSolid
import me.onvo.design.icons.vector
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

@OptIn(ExperimentalTestApi::class)
class DesignTests {
    @Test
    fun `every icon and logo can be drawn`() {
        for (icon in OnvoIcon.entries) {
            assertTrue(icon.vector().root.size > 0, icon.name)
            if (icon.hasSolid) assertTrue(icon.vector(isSolid = true) !== icon.vector(), icon.name)
        }
        for (brand in SocialBrand.entries) assertTrue(brand.vector.root.size > 0, brand.name)
    }

    @Test
    fun `every code of a profile link has a logo`() {
        for (code in "ig tw tk yt sp gh ln fb sc pt sn rd wa bh an gm".split(' ')) assertNotNull(SocialBrand.of(code), code)
        assertEquals(null, SocialBrand.of("nope"))
    }

    @Test
    fun `text has enough contrast on every surface it stands on`() {
        for (colors in listOf(OnvoColors.Light, OnvoColors.Dark, OnvoColors.Light.strong(), OnvoColors.Dark.strong())) {
            for (surface in listOf(colors.canvas, colors.card, colors.cardRaised, colors.sheet)) {
                for (text in listOf(colors.text, colors.textSecondary, colors.textTertiary, colors.danger, colors.warning, colors.accent)) {
                    val ratio = contrast(text, surface)
                    assertTrue(ratio >= 4.5f, "dark=${colors.isDark} $text on $surface is $ratio")
                }
            }
            assertTrue(contrast(colors.onAction, colors.action) >= 4.5f)
            assertTrue(contrast(colors.onActionSecondary, colors.action) >= 4.5f)
        }
    }

    private fun contrast(
        front: Color,
        back: Color,
    ): Float {
        val a = front.compositeOver(back).luminance() + 0.05f
        val b = back.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }

    @Test
    fun `a press plays its haptic before the action and a disabled one does nothing`() = runComposeUiTest {
        val events = mutableListOf<String>()
        setContent {
            OnvoTheme(isDark = true) {
                CompositionLocalProvider(LocalHaptics provides Haptics { events += it.name }) {
                    Column {
                        Column(
                            Modifier
                                .testTag(
                                    "on",
                                ).pressable({ events += "click" }, haptic = Haptic.Tap, onLongClick = { events += "hold" })
                                .size(60.dp),
                        ) {}
                        Column(Modifier.testTag("off").pressable({ events += "never" }, enabled = false).size(60.dp)) {}
                    }
                }
            }
        }
        onNodeWithTag("on").assertHasClickAction().performClick()
        assertEquals(listOf("Tap", "click"), events)
        onNodeWithTag("on").performTouchInput { longClick() }
        assertEquals("hold", events.last())
        onNodeWithTag("off").assertIsNotEnabled().performClick()
        assertTrue("never" !in events)
    }

    @Test
    fun `a rolling count reads as one text and keeps its width while a digit changes`() = runComposeUiTest {
        var count by mutableIntStateOf(1_118)
        setContent { OnvoTheme(isDark = true) { AnimatedCount(count, Modifier.testTag("count")) } }
        onNodeWithText("1118").assertExists()
        count = 1_117
        waitForIdle()
        val before = onNodeWithTag("count").getUnclippedBoundsInRoot().width
        count = 1_119
        waitForIdle()
        onNodeWithText("1119").assertExists()
        assertTrue(abs((onNodeWithTag("count").getUnclippedBoundsInRoot().width - before).value) < 0.5f)
        count = 987
        waitForIdle()
        onNodeWithText("987").assertExists()
    }
}
