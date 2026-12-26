package me.onvo.feature.agents.connect

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.agents.list.AgentsIntent
import me.onvo.feature.agents.list.LinkState

/** A link that waits for its agent. */
@Composable
internal fun WaitingCard(
    link: LinkState,
    onIntent: (AgentsIntent) -> Unit,
    isRaised: Boolean,
) {
    val colors = OnvoTheme.colors
    Card(isRaised = isRaised) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            WaitingArt()
            Text(
                tr(if (link.isInHand) "agents.connect.sentTitle" else "agents.entry.waiting"),
                Modifier.semantics { heading() },
                style = OnvoTheme.type.title2,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            Text(
                tr(if (link.isInHand) "agents.connect.sentText" else "agents.connect.waitingText"),
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (link.until != null) {
                Text(
                    tr("agents.connect.expiresIn", "time" to OnvoFormat.duration(remaining(link.until))),
                    style =
                        OnvoTheme.type.meta
                            .copy(fontWeight = FontWeight.SemiBold)
                            .tabular(),
                    color = colors.accent,
                )
            }
            OnvoButton(
                tr("agents.connect.cancelLink"),
                { onIntent(AgentsIntent.AskToCancelLink(true)) },
                kind = ButtonKind.Plain,
                isLoading = link.isCanceling,
            )
        }
    }
}

/** Counts down without asking the server every second. */
@Composable
private fun remaining(until: Instant): Duration {
    val now by produceState(Clock.System.now(), until) {
        while (value < until) {
            delay(1_000.milliseconds)
            value = Clock.System.now()
        }
    }
    return (until - now).coerceAtLeast(Duration.ZERO)
}

/** Two ends that look for each other: ONVO on one side, the agent on the other. */
@Composable
private fun WaitingArt() {
    val colors = OnvoTheme.colors
    Row(
        Modifier.padding(vertical = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(60.dp).clip(OnvoShape.xl).background(colors.action), contentAlignment = Alignment.Center) {
            Icon(OnvoIcon.Link, label = null, size = 28.dp, tint = colors.onAction)
        }
        if (LocalReduceMotion.current) repeat(DOTS) { Dot { 1f } } else Dots()
        Box(Modifier.size(60.dp).clip(OnvoShape.xl).background(colors.fill), contentAlignment = Alignment.Center) {
            Icon(OnvoIcon.Bot, label = null, size = 28.dp, tint = colors.text)
        }
    }
}

@Composable
private fun Dots() {
    val waves = rememberInfiniteTransition(label = "waiting")
    repeat(DOTS) { index ->
        val glow =
            waves.animateFloat(
                0.25f,
                1f,
                infiniteRepeatable(tween(700), RepeatMode.Reverse, StartOffset(index * 220)),
                label = "dot",
            )
        Dot { glow.value }
    }
}

@Composable
private fun Dot(glow: () -> Float) =
    Box(Modifier.size(6.dp).graphicsLayer { alpha = glow() }.background(OnvoTheme.colors.accent, CircleShape))

private const val DOTS = 3
