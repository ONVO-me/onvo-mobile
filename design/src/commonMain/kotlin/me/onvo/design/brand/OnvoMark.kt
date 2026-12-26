package me.onvo.design.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The compact VO mark, nearly twice as wide as high. The V stays on the left in Arabic, too. */
@Composable
fun OnvoMark(
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    tint: Color = LocalContentColor.current,
    label: String? = null,
) = Image(
    painter = rememberVectorPainter(BrandVectors.mark),
    contentDescription = label,
    modifier = modifier.height(height).aspectRatio(BrandVectors.mark.viewportWidth / BrandVectors.mark.viewportHeight),
    colorFilter = ColorFilter.tint(tint),
)

/** The full name, the primary logo. [height] is the height of the letters with the square. */
@Composable
fun OnvoWordmark(
    modifier: Modifier = Modifier,
    height: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    label: String? = "ONVO",
) = Image(
    painter = rememberVectorPainter(BrandVectors.wordmark),
    contentDescription = label,
    modifier = modifier.height(height).aspectRatio(BrandVectors.wordmark.viewportWidth / BrandVectors.wordmark.viewportHeight),
    colorFilter = ColorFilter.tint(tint),
)
