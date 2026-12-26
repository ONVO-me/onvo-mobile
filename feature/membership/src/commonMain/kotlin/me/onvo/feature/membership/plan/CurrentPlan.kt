package me.onvo.feature.membership.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.text.formatDate
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.membership.PlanEnd

/** The plan of this member, until when it runs and who bills it. */
@Composable
internal fun CurrentPlan(
    status: MembershipStatus,
    tier: Membership,
    seal: BadgeArtwork,
    action: @Composable () -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        PlanSeal(seal, Modifier.padding(top = OnvoSpacing.lg))
        Column(
            Modifier.semantics(mergeDescendants = true) { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                tr("membership.state.current"),
                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
            )
            Text(
                tr(if (tier == Membership.Creator) "membership.android.creator" else "premium.title"),
                style = OnvoTheme.type.largeTitle,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            status.end?.let {
                Text(
                    tr(if (it is PlanEnd.Renews) "premium.activeRenew" else "membership.state.until", "date" to formatDate(it.at)),
                    style = OnvoTheme.type.callout,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                tr(
                    when (status.source) {
                        BillingSource.AppStore -> "membership.android.billedApple"
                        BillingSource.GooglePlay -> "membership.state.billedWeb"
                        BillingSource.Web -> "membership.state.billedWeb"
                        BillingSource.Other, null -> "membership.state.billedWebHint"
                    },
                ),
                style = OnvoTheme.type.meta,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
            )
        }
        action()
    }
}
