package me.onvo.feature.auth.links

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyArtImage
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.auth.parts.AuthColumn

internal sealed interface OutcomeArt {
    data class Good(val icon: OnvoIcon) : OutcomeArt

    data class Bad(val art: EmptyArt) : OutcomeArt
}

/** The result of a link from a mail: a picture, what happened, and one way on. */
@Composable
internal fun LinkOutcome(
    art: OutcomeArt,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = AuthColumn).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (art) {
                is OutcomeArt.Good -> Medal(art.icon)
                is OutcomeArt.Bad -> EmptyArtImage(art.art, size = 128.dp)
            }
            Column(
                Modifier.padding(top = OnvoSpacing.xl).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                Text(title, style = OnvoTheme.type.title, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(text, style = OnvoTheme.type.body, color = OnvoTheme.colors.textSecondary, textAlign = TextAlign.Center)
            }
            Column(
                Modifier.padding(top = OnvoSpacing.xxl).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                content = actions,
            )
        }
    }
}

/** Lands with a small jump, because the answer was waited for. */
@Composable
private fun Medal(icon: OnvoIcon) {
    val colors = OnvoTheme.colors
    val isStill = LocalReduceMotion.current
    val scale = remember(icon) { Animatable(if (isStill) 1f else 0.7f) }
    LaunchedEffect(icon) { scale.animateTo(1f, OnvoMotion.pop()) }
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }.size(96.dp)
            .background(colors.action, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, isSolid = true, size = 46.dp, tint = colors.onAction)
    }
}
