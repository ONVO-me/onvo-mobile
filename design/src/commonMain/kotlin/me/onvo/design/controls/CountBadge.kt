package me.onvo.design.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** A lemon count, shown only above zero. Large numbers end in a plus. The thing it sits on says the number to TalkBack. */
@Composable
fun CountBadge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    // The last number stays while the badge shrinks away.
    var shown by remember { mutableIntStateOf(count) }
    if (count > 0) shown = count
    AnimatedVisibility(
        visible = count > 0,
        modifier = modifier.clearAndSetSemantics {},
        enter = scaleIn(OnvoMotion.pop()) + fadeIn(OnvoMotion.fade()),
        exit = scaleOut(OnvoMotion.control()) + fadeOut(OnvoMotion.fade()),
    ) {
        Box(
            Modifier
                .background(OnvoTheme.colors.canvas, OnvoShape.pill)
                .padding(2.dp)
                .background(OnvoTheme.colors.action, OnvoShape.pill)
                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Label(
                text = if (shown > 99) OnvoFormat.leftToRight("99+") else shown.toString(),
                style =
                    OnvoTheme.type.caption.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        lineHeight = 1.1.em,
                        fontFeatureSettings = "tnum",
                    ),
                color = OnvoTheme.colors.onAction,
                maxLines = 1,
            )
        }
    }
}

/**
 * A count on the upper end corner of an icon in the middle of this box. A wide count grows towards the
 * inside, so that it stays within the margin of the page.
 */
@Composable
internal fun BoxScope.CornerBadge(
    count: Int,
    iconSize: Dp,
) {
    CountBadge(
        count,
        Modifier.align(Alignment.Center).layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(0, 0) {
                val half = (iconSize / 2).roundToPx()
                val end = half + 9.dp.roundToPx()
                placeable.placeRelative(end - placeable.width, -half - 7.dp.roundToPx())
            }
        },
    )
}
