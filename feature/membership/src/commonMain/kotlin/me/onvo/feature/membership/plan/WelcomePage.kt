package me.onvo.feature.membership.plan

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership
import me.onvo.feature.membership.badge.BadgePicker

/** Greets a member once when a plan has started. */
@Composable
internal fun WelcomePage(
    state: MembershipState,
    tier: Membership,
    onIntent: (MembershipIntent) -> Unit,
    /** Back to the locked feature that is open now, or on to the rooms. */
    onNext: () -> Unit,
    isRaised: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val isStill = LocalReduceMotion.current
    val landing = remember { Animatable(if (isStill) 1f else 0f) }
    val haptics = rememberHaptics()
    LaunchedEffect(Unit) {
        haptics.success()
        landing.animateTo(1f, OnvoMotion.pop())
    }
    val isCreator = tier == Membership.Creator
    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlanSeal(
            if (isCreator) state.badge.chosen else tier.seal,
            Modifier.padding(top = OnvoSpacing.xxl).graphicsLayer {
                scaleX = 0.4f + 0.6f * landing.value
                scaleY = scaleX
            },
            size = 112.dp,
            tilt = { -40f + 50f * landing.value },
        )
        Column(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Text(
                tr(if (isCreator) "membership.welcome.creatorTitle" else "membership.welcome.title"),
                Modifier.semantics { heading() },
                style = OnvoTheme.type.largeTitle,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            val name = state.me?.name.orEmpty()
            Text(
                when {
                    isCreator -> tr("membership.welcome.creatorBody")
                    name.isEmpty() -> tr("membership.welcome.bodyNoName")
                    else -> tr("membership.welcome.body", "name" to name)
                },
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (isCreator) {
            BadgePicker(state.me, state.badge, { onIntent(MembershipIntent.ChooseBadge(it)) }, isRaised)
        } else {
            Card(padding = OnvoSpacing.xl, spacing = OnvoSpacing.xl, isRaised = isRaised) {
                News(OnvoIcon.Waveform, "membership.welcome.voice")
                News(OnvoIcon.CheckDouble, "membership.welcome.receipts")
                News(OnvoIcon.Link, "membership.welcome.link")
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                tr(if (state.focus.topic != null) "membership.welcome.continue" else "membership.welcome.rooms"),
                {
                    onIntent(MembershipIntent.Greeted)
                    onNext()
                },
                size = ButtonSize.Large,
                fullWidth = true,
            )
            OnvoButton(
                tr("membership.welcome.plan"),
                { onIntent(MembershipIntent.Greeted) },
                kind = ButtonKind.Plain,
                size = ButtonSize.Large,
                fullWidth = true,
            )
        }
    }
}

@Composable
private fun News(
    icon: OnvoIcon,
    key: String,
) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Icon(icon, label = null, size = 22.dp, tint = OnvoTheme.colors.accent)
    Text(tr(key), Modifier.weight(1f), style = OnvoTheme.type.callout, color = OnvoTheme.colors.text)
}
