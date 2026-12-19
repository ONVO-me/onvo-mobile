package me.onvo.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.ui.theme.OnvoColor

/** Lucide BadgeCheck outline matching the ONVO web & iOS verified badge. */
@Composable
fun VerifiedBadge(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    decorative: Boolean = false,
    color: Color = OnvoColor.verified,
) {
    Icon(
        imageVector = VerifiedBadgeVector,
        contentDescription = if (decorative) null else tr("premium.feature.verified"),
        tint = color,
        modifier = modifier.size(size),
    )
}

// Lucide v0.562.0, BadgeCheck (ISC). Exact SVG paths; see THIRD_PARTY_NOTICES.md.
private val VerifiedBadgeVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "OnvoVerifiedBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        listOf(
            "M3.85 8.62a4 4 0 0 1 4.78-4.77 4 4 0 0 1 6.74 0 4 4 0 0 1 4.78 4.78 " +
                "4 4 0 0 1 0 6.74 4 4 0 0 1-4.77 4.78 4 4 0 0 1-6.75 0 4 4 0 0 1-4.78-4.77 4 4 0 0 1 0-6.76Z",
            "m9 12 2 2 4-4",
        ).forEach { path ->
            addPath(
                pathData = addPathNodes(path),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}
