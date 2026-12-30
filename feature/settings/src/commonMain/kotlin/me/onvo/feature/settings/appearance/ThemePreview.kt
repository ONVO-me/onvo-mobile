package me.onvo.feature.settings.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.domain.settings.ThemePreference

/** A tiny ONVO in the colors of [theme]. "System" shows one half of each. */
@Composable
internal fun ThemePreview(
    theme: ThemePreference,
    edge: Color,
    edgeWidth: Dp,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(OnvoShape.lg)
            .border(edgeWidth, edge, OnvoShape.lg)
            .clearAndSetSemantics {},
    ) {
        when (theme) {
            ThemePreference.Light -> MiniPage(isDark = false)
            ThemePreference.Dark -> MiniPage(isDark = true)
            ThemePreference.System -> {
                MiniPage(isDark = false)
                MiniPage(
                    isDark = true,
                    modifier =
                        Modifier.drawWithContent {
                            val half = size.width / 2
                            val start = if (layoutDirection == LayoutDirection.Ltr) half else 0f
                            clipRect(left = start, right = start + half) { this@drawWithContent.drawContent() }
                        },
                )
            }
        }
    }
}

/** A bar, a cover, two lines and the lemon button. */
@Composable
private fun MiniPage(
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    // Draws only colored boxes (no text); avoid nesting 4x `OnvoTheme` font/typeface resolution.
    val colors = if (isDark) OnvoColors.Dark else OnvoColors.Light
    Column(modifier.fillMaxSize().background(colors.canvas).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(colors.fill, CircleShape))
            Box(Modifier.size(30.dp, 5.dp).background(colors.text, CircleShape))
        }
        Box(Modifier.fillMaxWidth().height(48.dp).background(colors.fill, OnvoShape.sm))
        Box(Modifier.fillMaxWidth(0.85f).height(5.dp).background(colors.textSecondary, CircleShape))
        Box(Modifier.fillMaxWidth(0.6f).height(5.dp).background(colors.textTertiary, CircleShape))
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(16.dp).background(colors.action, CircleShape))
    }
}
