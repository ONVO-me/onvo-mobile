package me.onvo.feature.auth.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.brand.ProviderBrand
import me.onvo.design.brand.ProviderMark
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.SignInProvider

/**
 * The providers next to each other, or below each other when the words need the room. All of them
 * look the same, so that none is pushed.
 */
@Composable
fun ProviderButtons(
    providers: List<SignInProvider>,
    running: SignInProvider?,
    enabled: Boolean,
    onStart: (SignInProvider) -> Unit,
    modifier: Modifier = Modifier,
    lastWay: String? = null,
) {
    if (providers.isEmpty()) return
    val isStacked = providers.size == 1 || LocalDensity.current.fontScale > 1.3f
    val button: @Composable (SignInProvider, Boolean, Modifier) -> Unit = { provider, full, place ->
        ProviderButton(
            provider = provider,
            isFull = full,
            isRunning = running == provider,
            isLastUsed = lastWay == provider.wire,
            enabled = enabled,
            onClick = { onStart(provider) },
            modifier = place.alpha(if (running == null || running == provider) 1f else 0.42f),
        )
    }
    if (isStacked) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (provider in providers) button(provider, true, Modifier.fillMaxWidth())
        }
    } else if (providers.size >= 3) {
        // When Apple is present alongside Google/X on iOS, give the primary platform provider a
        // full-width pill (App Store Guideline 4.8) above the balanced 2-column row so labels
        // never wrap on compact iPhones.
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            button(providers.first(), true, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (provider in providers.drop(1)) button(provider, false, Modifier.weight(1f))
            }
        }
    } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (provider in providers) button(provider, false, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ProviderButton(
    provider: SignInProvider,
    isFull: Boolean,
    isRunning: Boolean,
    isLastUsed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val title = tr("auth.android.with", "provider" to provider.label)
    val lastUsed = tr("auth.welcome.lastUsed")
    val loading = tr("common.loading")
    Row(
        modifier
            .pressable(onClick, enabled = enabled && !isRunning, shape = OnvoShape.pill, interactionSource = interactions)
            .semantics(mergeDescendants = true) {
                contentDescription = if (isLastUsed) "$title, $lastUsed" else title
                if (isRunning) stateDescription = loading
            }.background(if (isPressed) colors.fillPressed else colors.fill, OnvoShape.pill)
            .heightIn(min = 52.dp)
            .padding(horizontal = OnvoSpacing.lg, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (isRunning) Spinner(size = 20.dp, color = colors.text) else ProviderMark(provider.brand, tint = colors.text)
        }
        Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (isFull) title else provider.label, style = OnvoTheme.type.headline, textAlign = TextAlign.Center)
            if (isLastUsed) Text(lastUsed, style = OnvoTheme.type.caption, color = colors.textSecondary)
        }
    }
}

private val SignInProvider.brand: ProviderBrand
    get() = when (this) {
        SignInProvider.Google -> ProviderBrand.Google
        SignInProvider.Apple -> ProviderBrand.Apple
        SignInProvider.Twitter -> ProviderBrand.X
    }
