package me.onvo.feature.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing

/** One column of text and controls that does not grow with a tablet. Its parent centers it. */
internal fun Modifier.readable(margin: Dp = OnvoSpacing.page): Modifier =
    widthIn(max = OnvoSize.readable + margin * 2).fillMaxWidth().padding(horizontal = margin)

/** The light of the brand, where the work begins. */
internal fun Modifier.brandGlow(
    /** From 0 to 1, start to end and top to bottom. */
    x: Float,
    y: Float,
    radius: Dp = 260.dp,
    strength: Float = 1f,
): Modifier = drawBehind {
    val place = if (layoutDirection == LayoutDirection.Rtl) 1 - x else x
    drawRect(
        Brush.radialGradient(
            listOf(OnvoColors.BrandGlow.copy(alpha = OnvoColors.BrandGlow.alpha * strength), Color.Transparent),
            center = Offset(size.width * place, size.height * y),
            radius = radius.toPx(),
        ),
    )
}

/** The buttons below the content of a sheet, in reach of the thumb. */
@Composable
internal fun ColumnScope.SheetActions(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.align(Alignment.CenterHorizontally).readable().padding(vertical = OnvoSpacing.md)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The content of a sheet that the app presents. */
@Composable
internal fun InColumn(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth(), content = content)
