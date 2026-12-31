package me.onvo.feature.membership.plan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.BillingSource
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipStatus
import me.onvo.domain.membership.WebPayment
import me.onvo.feature.membership.badge.BadgePicker
import me.onvo.feature.membership.plan.MembershipState.Stage
import me.onvo.navigation.MembershipTopic
import me.onvo.platform.billing.BillingPeriod
import me.onvo.platform.billing.BillingPlatform

/** Places that the page leads to. */
class MembershipLinks(
    val onSignIn: () -> Unit = {},
    val onAddLogin: () -> Unit = {},
    val onLinkCard: () -> Unit = {},
    val onTerms: () -> Unit = {},
    val onPrivacy: () -> Unit = {},
)

/** The plans, without a title and without scrolling: part of the settings or of a sheet. */
@Composable
internal fun MembershipPage(
    state: MembershipState,
    onIntent: (MembershipIntent) -> Unit,
    links: MembershipLinks,
    isRaised: Boolean,
    modifier: Modifier = Modifier,
) = Column(
    modifier.widthIn(max = 560.dp).fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    when (state.stage) {
        Stage.Loading -> PlanSkeleton()
        Stage.Failed ->
            EmptyState(tr("membership.error.load"), icon = OnvoIcon.Offline) {
                OnvoButton(
                    tr("common.retry"),
                    { onIntent(MembershipIntent.Refresh) },
                    icon = OnvoIcon.Refresh,
                    kind = ButtonKind.Secondary,
                    isLoading = state.isRefreshing,
                )
            }
        Stage.Guest -> {
            Plans(state, onIntent, isRaised)
            when (state.guestNotice) {
                MembershipState.GuestNotice.OtherAccount ->
                    InfoNote(
                        tr("membership.other.title"),
                        icon = OnvoIcon.Alert,
                        tone = NoteTone.Warning,
                        actionTitle = tr("shell.guest.signIn"),
                        onAction = links.onSignIn,
                    )
                MembershipState.GuestNotice.Later ->
                    InfoNote(
                        tr("membership.guest.later"),
                        icon = OnvoIcon.PersonPlus,
                        tone = NoteTone.Highlight,
                        actionTitle = tr("shell.guest.signIn"),
                        onAction = links.onSignIn,
                    )
                null -> Unit
            }
            if (state.billingAvailable && state.billingPlatform == BillingPlatform.AppStore && state.effectiveShown == Membership.Plus) {
                InfoNote(tr("membership.guest.note"), icon = OnvoIcon.Person, tone = NoteTone.Highlight)
                StorePurchaseSection(state, onIntent)
                OnvoButton(tr("membership.action.signIn"), links.onSignIn, kind = ButtonKind.Plain, fullWidth = true)
            } else {
                Elsewhere {
                    OnvoButton(tr("membership.action.signIn"), links.onSignIn, size = ButtonSize.Large, fullWidth = true)
                }
            }
            Footer(links, showsAiNote = state.effectiveShown == Membership.Creator)
        }
        Stage.Ready -> {
            if (state.isStale) InfoNote(tr("membership.state.stale"), icon = OnvoIcon.Offline)
            state.status?.payment?.let { PaymentNote(it, state.isRefreshing) { onIntent(MembershipIntent.Refresh) } }
            val status = state.status
            val tier = status?.tier
            if (status != null && tier != null) {
                Member(state, status, tier, onIntent, links, isRaised)
            } else {
                Plans(state, onIntent, isRaised)
                if (state.billingAvailable && state.effectiveShown == Membership.Plus) {
                    StorePurchaseSection(state, onIntent)
                } else {
                    Elsewhere { RefreshButton(state.isRefreshing, onIntent) }
                }
            }
            Footer(links, showsAiNote = (tier ?: state.effectiveShown) == Membership.Creator)
        }
    }
}

@Composable
private fun Member(
    state: MembershipState,
    status: MembershipStatus,
    tier: Membership,
    onIntent: (MembershipIntent) -> Unit,
    links: MembershipLinks,
    isRaised: Boolean,
) {
    CurrentPlan(status, tier, if (tier == Membership.Creator) state.badge.chosen else tier.seal) {
        val canManageStore =
            state.billingAvailable &&
                ((status.source == BillingSource.AppStore && state.billingPlatform == BillingPlatform.AppStore) ||
                    (status.source == BillingSource.GooglePlay && state.billingPlatform == BillingPlatform.GooglePlay))
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            if (canManageStore) {
                OnvoButton(
                    tr("membership.action.manage"),
                    { onIntent(MembershipIntent.ManageSubscription) },
                    kind = ButtonKind.Secondary,
                )
            }
            RefreshButton(state.isRefreshing, onIntent)
        }
    }
    if (state.needsLogin) {
        InfoNote(
            tr("membership.guest.more"),
            icon = OnvoIcon.Key,
            tone = NoteTone.Highlight,
            actionTitle = tr("membership.guest.addLogin"),
            onAction = links.onAddLogin,
        )
    }
    if (tier == Membership.Creator) BadgePicker(state.me, state.badge, { onIntent(MembershipIntent.ChooseBadge(it)) }, isRaised)
    BenefitList(state.features, state.focus.feature, isRaised)
    GroupedSection(isRaised = isRaised) {
        ActionRow(
            tr("premium.linkCard.title"),
            links.onLinkCard,
            detail = tr("membership.plus.link"),
            icon = OnvoIcon.Link,
            accessory = RowAccessory.Chevron,
        )
    }
    PlanComparison(tier, isRaised)
}

private val MembershipState.headingKey: String
    get() {
        val isCreator = effectiveShown == Membership.Creator
        return when {
            focus.topic == MembershipTopic.Builder && isCreator -> "membership.heading.builder"
            // Somebody who came to look at their plan reads what they have.
            focus.topic == null && stage != Stage.Guest -> "membership.heading.free"
            isCreator -> "membership.android.creator"
            else -> "premium.title"
        }
    }

/** What the plans add, for somebody without one. */
@Composable
private fun Plans(
    state: MembershipState,
    onIntent: (MembershipIntent) -> Unit,
    isRaised: Boolean,
) {
    val shown = state.effectiveShown
    val isCreator = shown == Membership.Creator
    PlanHero(
        art = shown.seal,
        title = tr(state.headingKey),
        text = tr(if (isCreator) "membership.android.purposeCreator" else "membership.purpose.plus"),
        person = state.me,
        isAboutPage = state.focus.topic == MembershipTopic.Links || state.focus.topic == MembershipTopic.Profile,
    )
    if (state.showsCreatorTab) {
        SegmentedPills(
            selection = shown,
            choices =
                persistentListOf(
                    Choice(Membership.Plus, tr("membership.plan.plus")),
                    Choice(Membership.Creator, tr("membership.plan.creator")),
                ),
            onSelect = { onIntent(MembershipIntent.Show(it)) },
            fullWidth = true,
            label = tr("membership.plan.label"),
        )
    }
    BenefitList(state.features, state.focus.feature, isRaised)
    PlanComparison(current = null, isRaised)
}

/** Localized App Store (StoreKit 2) and Google Play Billing purchase + Restore controls (D-003). */
@Composable
private fun StorePurchaseSection(
    state: MembershipState,
    onIntent: (MembershipIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    val monthly = state.storeProducts.firstOrNull { it.period == BillingPeriod.Monthly }
    val annual = state.storeProducts.firstOrNull { it.period == BillingPeriod.Annual }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            PeriodCard(
                label = tr("membership.period.monthly"),
                price = monthly?.displayPrice ?: "$6",
                selected = state.selectedPeriod == BillingPeriod.Monthly,
                onClick = { onIntent(MembershipIntent.ChoosePeriod(BillingPeriod.Monthly)) },
                modifier = Modifier.weight(1f),
            )
            PeriodCard(
                label = tr("membership.period.yearly"),
                price = annual?.displayPrice ?: "$60",
                selected = state.selectedPeriod == BillingPeriod.Annual,
                onClick = { onIntent(MembershipIntent.ChoosePeriod(BillingPeriod.Annual)) },
                modifier = Modifier.weight(1f),
            )
        }
        OnvoButton(
            title = tr("membership.action.subscribePlus"),
            onClick = { onIntent(MembershipIntent.Subscribe) },
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isPurchasing,
        )
        OnvoButton(
            title = tr("membership.action.restore"),
            onClick = { onIntent(MembershipIntent.Restore) },
            kind = ButtonKind.Secondary,
            isLoading = state.isRestoring,
        )
    }
}

@Composable
private fun PeriodCard(
    label: String,
    price: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = OnvoShape.card,
        color = colors.card,
        border = if (selected) BorderStroke(2.dp, colors.accent) else null,
    ) {
        Column(
            Modifier.padding(vertical = OnvoSpacing.md, horizontal = OnvoSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = OnvoTheme.type.meta, color = colors.textSecondary)
            Text(price, style = OnvoTheme.type.title.copy(fontWeight = FontWeight.SemiBold), color = colors.text)
        }
    }
}

/** A plan belongs to the account, whichever device it was taken on. */
@Composable
private fun Elsewhere(action: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
) {
    Text(
        tr("membership.android.elsewhere"),
        style = OnvoTheme.type.callout,
        color = OnvoTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
    )
    action()
}

@Composable
private fun RefreshButton(
    isRefreshing: Boolean,
    onIntent: (MembershipIntent) -> Unit,
) = OnvoButton(
    tr("membership.android.refresh"),
    { onIntent(MembershipIntent.Refresh) },
    icon = OnvoIcon.Refresh,
    kind = ButtonKind.Secondary,
    isLoading = isRefreshing,
)

/** Something about a payment on the web that is not settled. This app can only look again. */
@Composable
private fun PaymentNote(
    payment: WebPayment,
    isRefreshing: Boolean,
    onCheck: () -> Unit,
) = when (payment) {
    WebPayment.Due ->
        InfoNote(
            tr("membership.payment.title") + ". " + tr("membership.payment.web"),
            icon = OnvoIcon.Wallet,
            tone = NoteTone.Warning,
            actionTitle = if (isRefreshing) null else tr("membership.action.checkAgain"),
            onAction = onCheck,
        )
    WebPayment.Waiting ->
        InfoNote(
            tr("membership.payment.webWaiting"),
            icon = OnvoIcon.Hourglass,
            actionTitle = if (isRefreshing) null else tr("membership.action.checkAgain"),
            onAction = onCheck,
        )
}

@Composable
private fun Footer(
    links: MembershipLinks,
    showsAiNote: Boolean,
) = Column(
    Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
) {
    FlowLayout(spacing = OnvoSpacing.lg, lineSpacing = 0.dp, alignment = Alignment.CenterHorizontally) {
        LegalLink(tr("settings.about.terms"), links.onTerms)
        LegalLink(tr("settings.about.privacy"), links.onPrivacy)
    }
    if (showsAiNote) {
        Text(
            tr("membership.note.ai"),
            style = OnvoTheme.type.caption,
            color = OnvoTheme.colors.textTertiary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LegalLink(
    title: String,
    onClick: () -> Unit,
) = Text(
    title,
    Modifier.pressable(onClick).padding(vertical = (OnvoSize.touch - 20.dp) / 2),
    style = OnvoTheme.type.meta.copy(textDecoration = TextDecoration.Underline),
    color = OnvoTheme.colors.textSecondary,
)

@Composable
private fun PlanSkeleton() = Column(
    Modifier.fillMaxWidth().skeleton(),
    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        SkeletonCircle(Modifier.padding(top = OnvoSpacing.xl), size = 88.dp)
        SkeletonLine(width = 190.dp, height = 26.dp)
        SkeletonLine(width = 230.dp)
    }
    SkeletonBox(Modifier.fillMaxWidth().height(46.dp))
    Column(Modifier.fillMaxWidth().padding(OnvoSpacing.lg), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        repeat(5) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonCircle(size = 24.dp)
                SkeletonLine(width = if (row % 2 == 0) 210.dp else 160.dp)
            }
        }
    }
}
