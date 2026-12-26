package me.onvo.feature.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hairline
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** One row of a card that a lazy list draws in pieces. */
@Composable
internal fun RowCard(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val card = OnvoShape.card
    val none = CornerSize(0)
    val shape =
        RoundedCornerShape(
            topStart = if (isFirst) card.topStart else none,
            topEnd = if (isFirst) card.topEnd else none,
            bottomEnd = if (isLast) card.bottomEnd else none,
            bottomStart = if (isLast) card.bottomStart else none,
        )
    Box(modifier.fillMaxWidth().clip(shape).background(OnvoTheme.colors.card)) {
        content()
        // Under the words, not under the faces.
        if (!isLast) Hairline(Modifier.align(Alignment.BottomStart).padding(start = 72.dp, end = 14.dp))
    }
}
