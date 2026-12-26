package me.onvo.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** Where somebody is in a short series of steps. [step] starts at 1. */
@Composable
fun StepIndicator(
    step: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val label = tr("ui.steps", "step" to step, "total" to total)
    Row(
        modifier.widthIn(max = 280.dp).fillMaxWidth().clearAndSetSemantics { contentDescription = label },
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        for (index in 1..total) {
            val color by animateColorAsState(if (index <= step) colors.ring else colors.fillPressed, OnvoTheme.motion.layout())
            Spacer(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(OnvoShape.pill)
                    .background(color),
            )
        }
    }
}
