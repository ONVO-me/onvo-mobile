package me.onvo.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.settings.OgColorHex
import me.onvo.presentation.feature.settings.OgLinkCardEffect
import me.onvo.presentation.feature.settings.OgLinkCardViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * onvo Plus custom link card (OG) editor (ports iOS `OGLinkCardEditor.swift`).
 *
 * Exposed under Plus (`PremiumRoot`) so it is no longer orphaned, and uses [OgColorHex] to clamp
 * wide-gamut colors into valid sRGB `#RRGGBB` before `PUT settings/og` (fixes iOS bug #26).
 */
@Composable
fun OgLinkCardRoot(
    plusActive: Boolean,
    onBack: () -> Unit,
    onOpenPremium: () -> Unit = {},
    viewModel: OgLinkCardViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statusRepository: StatusRepository = koinInject()
    val status by statusRepository.status.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            OgLinkCardEffect.Saved -> ToastCenter.success(trNow("premium.linkCard.saved"))
            is OgLinkCardEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    val accentColor =
        OgColorHex.parseArgbLong(state.accentHex)?.let(::Color) ?: OnvoColor.brand
    val displayName =
        status?.user?.displayName?.takeIf { it.isNotBlank() }
            ?: status?.user?.username?.let { "@$it" }
            ?: "onvo"

    SettingsScaffold(
        title = tr("premium.linkCard.title"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            // Live preview section
            SettingsGroupCard(header = tr("premium.linkCard.preview")) {
                Box(Modifier.padding(OnvoSpacing.md)) {
                    OgCardPreview(
                        avatarUrl = status?.user?.avatarUrl,
                        displayName = displayName,
                        tagline = state.tagline,
                        accent = accentColor,
                    )
                }
            }

            if (plusActive) {
                // Accent swatches + custom hex
                SettingsGroupCard(header = tr("premium.linkCard.accent")) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OgColorHex.PRESET_SWATCHES.forEach { hex ->
                            val swatchColor = OgColorHex.parseArgbLong(hex)?.let(::Color) ?: OnvoColor.brand
                            val isSelected = OgColorHex.matches(state.accentHex, hex)
                            Box(
                                modifier =
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.dp, OnvoColor.label, CircleShape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable(role = Role.RadioButton) { viewModel.selectSwatch(hex) },
                            )
                        }
                    }
                    SettingsRowDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(0.5.dp, OnvoColor.separator, CircleShape),
                        )
                        SettingsFormField(
                            value = state.customHexInput,
                            placeholder = tr("premium.linkCard.customHex"),
                            onValueChange = viewModel::onCustomHexChanged,
                            horizontalPadding = 0.dp,
                            verticalPadding = 8.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Tagline
                SettingsGroupCard(header = tr("premium.linkCard.tagline")) {
                    SettingsFormField(
                        value = state.tagline,
                        placeholder = tr("premium.linkCard.taglinePlaceholder"),
                        onValueChange = viewModel::onTaglineChanged,
                        singleLine = false,
                        minLines = 1,
                        maxLines = 3,
                    )
                }

                // Save & Reset actions
                SettingsGroupCard {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .alpha(if (!state.saving) 1f else 0.45f)
                                .clickable(
                                    enabled = !state.saving,
                                    role = Role.Button,
                                    onClick = { viewModel.save() },
                                )
                                .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                    ) {
                        Text(
                            text =
                                if (state.saving) {
                                    tr("premium.linkCard.saving")
                                } else {
                                    tr("premium.linkCard.save")
                                },
                            style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                            color = OnvoColor.brand,
                        )
                    }
                    SettingsRowDivider()
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = !state.saving,
                                    role = Role.Button,
                                    onClick = { viewModel.resetToDefault() },
                                )
                                .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                    ) {
                        Text(
                            text = tr("premium.linkCard.reset"),
                            style = OnvoFont.body,
                            color = OnvoColor.secondaryLabel,
                        )
                    }
                }
            } else {
                SettingsGroupCard {
                    Text(
                        text = tr("premium.linkCard.lockedNote"),
                        style = OnvoFont.subheadline,
                        color = OnvoColor.secondaryLabel,
                        modifier = Modifier.padding(OnvoSpacing.lg),
                    )
                }
                SettingsGroupCard {
                    SettingsNavRow(
                        title = tr("premium.settings.viewPlans"),
                        onClick = onOpenPremium,
                    )
                }
            }

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}

@Composable
private fun OgCardPreview(
    avatarUrl: String?,
    displayName: String,
    tagline: String,
    accent: Color,
) {
    val bgBrush =
        Brush.verticalGradient(
            colors = listOf(accent.copy(alpha = 0.18f), OnvoColor.secondarySystemBackground),
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.lg))
                .background(bgBrush)
                .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Avatar(
                url = avatarUrl,
                name = displayName,
                size = 36.dp,
            )
            Text(
                text = displayName,
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
            )
        }
        Text(
            text = tagline.ifEmpty { tr("premium.linkCard.taglinePlaceholder") },
            style = OnvoFont.headline,
            color = if (tagline.isEmpty()) OnvoColor.secondaryLabel else OnvoColor.label,
        )
        Box(
            modifier =
                Modifier
                    .width(120.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(accent),
        )
    }
}
