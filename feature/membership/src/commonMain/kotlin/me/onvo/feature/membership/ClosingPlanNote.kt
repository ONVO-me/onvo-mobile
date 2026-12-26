package me.onvo.feature.membership

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.state.value
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.MembershipRepository
import org.koin.compose.koinInject

/**
 * Says that closing the account does not end a running subscription. It stands above the
 * confirmation and never blocks it. Nothing to say, nothing shown.
 */
@Composable
internal fun ClosingPlanNote(membership: MembershipRepository = koinInject()) {
    val plan by membership.status.collectAsStateWithLifecycle()
    LaunchedEffect(membership) { membership.refresh(force = false) }
    ClosingPlanNote(plan.value?.closingWarning)
}

@Composable
internal fun ClosingPlanNote(source: BillingSource?) {
    val key =
        when (source) {
            BillingSource.AppStore -> "membership.android.closeApple"
            BillingSource.GooglePlay -> "membership.close.web"
            BillingSource.Web -> "membership.close.web"
            BillingSource.Other, null -> return
        }
    InfoNote(tr(key), icon = OnvoIcon.Warning, tone = NoteTone.Warning)
}
