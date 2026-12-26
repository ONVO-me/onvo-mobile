package me.onvo.feature.membership.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.components.Card
import me.onvo.design.icons.Icon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** What a plan opens. The benefit that somebody was after is lit up. */
@Composable
internal fun BenefitList(
    features: ImmutableList<PlanFeature>,
    wanted: PlanFeature?,
    isRaised: Boolean,
) = Card(padding = OnvoSpacing.xl, spacing = 18.dp, isRaised = isRaised) {
    for (feature in features) BenefitRow(feature, feature == wanted)
}

@Composable
private fun BenefitRow(
    feature: PlanFeature,
    isWanted: Boolean,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.TopCenter) {
            if (feature.icon != null) {
                Icon(
                    feature.icon,
                    label = null,
                    isSolid = isWanted,
                    size = 22.dp,
                    tint = if (isWanted) colors.accent else colors.textSecondary,
                )
            } else if (feature.seal != null) {
                BadgeSeal(feature.seal, size = 22.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr(feature.titleKey), style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.text)
            if (feature.detailKey != null) Text(tr(feature.detailKey), style = OnvoTheme.type.meta, color = colors.textSecondary)
        }
    }
}
