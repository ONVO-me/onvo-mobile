package me.onvo.feature.membership.plan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.SheetHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.GameAddress
import me.onvo.domain.membership.Membership
import me.onvo.feature.membership.link.LinkCardSheet
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.GamesSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The settings page. The settings bring the title and the scrolling. */
@Composable
fun MembershipSectionRoot() = MembershipRoot(MembershipFocus(), isRaised = false)

/** The plans above any other page, opened from something that needs one. */
@Composable
fun MembershipSheetRoot(focus: MembershipFocus) = Column(Modifier.fillMaxSize()) {
    SheetHeader(tr("membership.title"))
    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, bottom = OnvoSpacing.xl),
        contentAlignment = Alignment.TopCenter,
    ) { MembershipRoot(focus, isRaised = true) }
}

@Composable
private fun MembershipRoot(
    focus: MembershipFocus,
    isRaised: Boolean,
) {
    val viewModel = koinViewModel<MembershipViewModel>(key = "plan-$focus-$isRaised") { parametersOf(focus) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator by rememberUpdatedState(LocalNavigator.current)
    val toasts = LocalToasts.current
    var editsLink by rememberSaveable { mutableStateOf(false) }
    // Somebody may come back from the place where the plan is billed.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(MembershipIntent.Appear)
        onPauseOrDispose {}
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is MembershipEffect.Success -> toasts.success(Strings.text(effect.textKey))
                is MembershipEffect.Problem -> toasts.error(Strings.text(effect.textKey))
            }
        }
    }
    val links =
        MembershipLinks(
            onSignIn = {
                navigator.asMember(SignInReason.Plans) { navigator.present(Sheet.Membership(focus.tier?.link, focus.topic)) }
            },
            onLinkCard = { editsLink = true },
            onTerms = { navigator.openUrl(GameAddress.SITE + "/terms") },
            onPrivacy = { navigator.openUrl(GameAddress.SITE + "/privacy") },
        )
    MembershipContent(state, viewModel::onIntent, links, isRaised) {
        if (isRaised) navigator.dismiss()
        if (focus.topic == null) {
            navigator.show(GamesSection.Rooms)
            navigator.open(null, AppTab.Games)
        }
    }
    if (editsLink) LinkCardSheet({ editsLink = false })
}

/** The greeting for a new plan, else the page. */
@Composable
internal fun MembershipContent(
    state: MembershipState,
    onIntent: (MembershipIntent) -> Unit,
    links: MembershipLinks,
    isRaised: Boolean,
    onNext: () -> Unit,
) = AnimatedContent(
    state.welcome,
    contentAlignment = Alignment.TopCenter,
    transitionSpec = { fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade()) },
    label = "membership",
) { tier ->
    if (tier != null) {
        WelcomePage(state, tier, onIntent, onNext, isRaised)
    } else {
        MembershipPage(state, onIntent, links, isRaised)
    }
}

private val Membership.link: AppLink.Plan get() = if (this == Membership.Creator) AppLink.Plan.Creator else AppLink.Plan.Plus
