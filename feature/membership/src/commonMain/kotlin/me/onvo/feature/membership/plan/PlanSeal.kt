package me.onvo.feature.membership.plan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.membership.Membership

val Membership.seal: BadgeArtwork get() = if (this == Membership.Creator) BadgeArtwork.Creator else BadgeArtwork.Plus

val Membership.titleKey: String get() = if (this == Membership.Creator) "membership.plan.creator" else "membership.plan.plus"

/** The seal of a plan on its soft light: blue for Plus, lemon for Creator. */
@Composable
internal fun PlanSeal(
    art: BadgeArtwork,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    tilt: () -> Float = { 10f },
) {
    val isStill = LocalReduceMotion.current
    // The light spreads over what is around it and takes no room.
    Box(modifier.size(size * 1.3f).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        AnimatedContent(
            art,
            transitionSpec = {
                val enter = fadeIn(OnvoMotion.fade())
                (if (isStill) enter else enter + scaleIn(OnvoMotion.pop(), initialScale = 0.8f)) togetherWith fadeOut(OnvoMotion.fade())
            },
            label = "seal",
        ) { shown ->
            val light = light(shown)
            Box(
                Modifier.size(size * 1.3f).drawBehind {
                    val reach = this.size.width * 1.3f
                    drawCircle(
                        Brush.radialGradient(
                            0f to light.copy(alpha = 0.34f),
                            0.5f to light.copy(alpha = 0.10f),
                            1f to Color.Transparent,
                            radius = reach,
                        ),
                        radius = reach,
                    )
                },
                contentAlignment = Alignment.Center,
            ) {
                BadgeSeal(shown, Modifier.graphicsLayer { rotationZ = tilt() }, size)
            }
        }
    }
}

@Composable
private fun light(art: BadgeArtwork): Color = when (art) {
    BadgeArtwork.Plus -> OnvoTheme.colors.verified
    BadgeArtwork.Arcade, BadgeArtwork.Crown -> OnvoTheme.colors.star
    // The accent is ink in the light theme, and would look like dirt.
    else -> OnvoTheme.colors.action
}
