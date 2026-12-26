package me.onvo.design.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * An icon of the ONVO set.
 *
 * [label] is what TalkBack says. Leave it null when a text beside the icon says the same.
 */
@Composable
fun Icon(
    icon: OnvoIcon,
    label: String?,
    modifier: Modifier = Modifier,
    isSolid: Boolean = false,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    val vector = remember(icon, isSolid) { icon.vector(isSolid) }
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = label,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** True when the set has a filled drawing of this icon. */
val OnvoIcon.hasSolid: Boolean get() = solid != null

private val vectors = HashMap<Pair<OnvoIcon, Boolean>, ImageVector>()

/** The drawing of an icon. Each one is read once. Call it on the main thread. */
fun OnvoIcon.vector(isSolid: Boolean = false): ImageVector = vectors.getOrPut(this to (isSolid && solid != null)) {
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = isDirectional,
        ).addPath(
            pathData = PathParser().parsePathString(if (isSolid) solid ?: line else line).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        ).build()
}
