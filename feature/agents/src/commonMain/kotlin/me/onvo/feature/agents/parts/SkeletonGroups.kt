package me.onvo.feature.agents.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.theme.OnvoSpacing

/** Cards of rows that are still loading. [rows] is the number of rows in each card. */
@Composable
internal fun SkeletonGroups(
    rows: List<Int>,
    modifier: Modifier = Modifier,
    isRaised: Boolean = false,
) = Column(modifier.fillMaxWidth().skeleton(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section)) {
    for (count in rows) {
        GroupedSection(isRaised = isRaised) {
            repeat(count) { index ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonCircle(size = 40.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                        SkeletonLine(width = if (index % 2 == 0) 160.dp else 120.dp)
                        SkeletonLine(width = if (index % 2 == 0) 220.dp else 240.dp, height = 10.dp)
                    }
                }
            }
        }
    }
}
