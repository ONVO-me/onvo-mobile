@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package me.onvo.ui.feature.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import kotlin.math.abs
import kotlin.math.roundToLong
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.domain.repository.SenderRegion
import me.onvo.presentation.feature.messages.SenderInfoViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoGlassButton
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * "Who asked" modal mirroring iOS `SenderInfoSheet.swift` with iOS bug #27 fixes:
 * - Displays Plus-gated sender ID, location, device, and optional `lat`/`lng` coordinates.
 * - Shows clear error feedback (inline + toast) when `GET messages/:id/sender-location` fails
 *   instead of swallowing errors.
 */
@Composable
fun SenderInfoSheet(
    message: Conversation,
    guestAvatarUrl: String?,
    onDismiss: () -> Unit,
    onOpenPremium: () -> Unit,
    viewModel: SenderInfoViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current
    val sheetState = rememberAdaptiveSheetState()
    val revealed = message.senderHint as? InboxSenderHint.Revealed

    LaunchedEffect(message.id) {
        viewModel.bind(message.id)
    }

    DisposableEffect(message.id) {
        onDispose { viewModel.reset() }
    }

    LaunchedEffect(state.error) {
        state.error?.let { err ->
            ToastCenter.error(err.resolve(strings))
        }
    }

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OnvoSpacing.lg)
                .padding(bottom = OnvoSpacing.xl)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            SheetHeader(onDismiss = onDismiss)

            SenderHero(
                guestAvatarUrl = guestAvatarUrl,
                isRevealed = revealed != null,
                precise = state.location?.precise == true,
            )

            if (revealed != null) {
                RevealedSenderContent(
                    hint = revealed,
                    location = state.location,
                    loadingLocation = state.isLoading,
                    errorMessage = state.error?.resolve(strings),
                    onFetchLocation = { viewModel.loadLocation(message.id) },
                )
            } else {
                LockedSenderUpsell(onOpenPremium = onOpenPremium)
            }
        }
    }
}

@Composable
private fun SheetHeader(onDismiss: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = tr("inbox.senderInfo.title"),
            style = OnvoFont.headline,
            color = OnvoColor.label,
            modifier = Modifier.align(Alignment.Center),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = tr("common.done"),
                tint = OnvoColor.secondaryLabel,
            )
        }
    }
}

@Composable
private fun SenderHero(
    guestAvatarUrl: String?,
    isRevealed: Boolean,
    precise: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        modifier = Modifier.padding(top = OnvoSpacing.xs),
    ) {
        Box(
            modifier = Modifier
                .shadow(elevation = 12.dp, shape = CircleShape, ambientColor = OnvoColor.brandGlow, spotColor = OnvoColor.brandGlow)
                .border(width = 2.5.dp, brush = OnvoColor.brandGradient, shape = CircleShape)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(
                url = guestAvatarUrl,
                name = tr("guest.name"),
                size = 76.dp,
                isGuest = guestAvatarUrl == null,
            )
        }

        Text(
            text = if (isRevealed) tr("inbox.senderInfo.subtitle") else tr("inbox.hint.bannerTitle"),
            style = OnvoFont.title3.copy(fontWeight = FontWeight.Bold),
            color = OnvoColor.label,
            textAlign = TextAlign.Center,
        )

        val subtitle = when {
            !isRevealed -> tr("inbox.senderInfo.lockedSubtitle")
            precise -> tr("inbox.senderInfo.precise")
            else -> tr("inbox.senderInfo.approx")
        }
        Text(
            text = subtitle,
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RevealedSenderContent(
    hint: InboxSenderHint.Revealed,
    location: SenderRegion?,
    loadingLocation: Boolean,
    errorMessage: String?,
    onFetchLocation: () -> Unit,
) {
    val idText = hint.id?.let { if (it.startsWith("#")) it else "#$it" } ?: "—"
    val locationParts = listOfNotNull(
        location?.city?.takeIf { it.isNotBlank() },
        location?.country?.takeIf { it.isNotBlank() } ?: hint.country?.takeIf { it.isNotBlank() },
    ).distinct()
    val locationText = locationParts.joinToString(", ").ifBlank { tr("inbox.hint.unknownLocation") }
    val deviceText = hint.device?.takeIf { it.isNotBlank() } ?: tr("inbox.hint.unknownDevice")
    val lat = location?.lat
    val lng = location?.lng
    val coordinatesText = if (lat != null && lng != null) {
        "${formatCoord(lat)}, ${formatCoord(lng)}"
    } else {
        null
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        SenderInfoCard {
            InfoRow(Icons.Filled.Tag, tr("inbox.senderInfo.senderId"), idText)
            HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            InfoRow(Icons.Filled.LocationOn, tr("inbox.senderInfo.location"), locationText)
            if (coordinatesText != null) {
                HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
                InfoRow(Icons.Filled.MyLocation, tr("inbox.senderInfo.coordinates"), coordinatesText)
            }
            HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            InfoRow(Icons.Filled.PhoneIphone, tr("inbox.senderInfo.device"), deviceText)
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = OnvoFont.footnote,
                color = OnvoColor.destructive,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        OnvoGlassButton(
            onClick = onFetchLocation,
            variant = GlassVariant.Regular,
            enabled = !loadingLocation,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(OnvoSpacing.sm))
            Text(
                text = tr("inbox.senderInfo.view"),
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
            )
            if (loadingLocation) {
                Spacer(Modifier.weight(1f))
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = OnvoColor.brand,
                )
            }
        }
    }
}

@Composable
private fun LockedSenderUpsell(onOpenPremium: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = tr("inbox.hint.bannerBody"),
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )

        SenderInfoCard {
            LockedRow(Icons.Filled.Tag, tr("inbox.senderInfo.senderId"))
            HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            LockedRow(Icons.Filled.LocationOn, tr("inbox.senderInfo.location"))
            HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            LockedRow(Icons.Filled.PhoneIphone, tr("inbox.senderInfo.device"))
        }

        OnvoGlassButton(
            onClick = onOpenPremium,
            variant = GlassVariant.Tinted(OnvoColor.brand),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(OnvoSpacing.sm))
            Text(
                text = tr("inbox.hint.bannerCta"),
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }

        Text(
            text = tr("premium.secure"),
            style = OnvoFont.caption2,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SenderInfoCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnvoRadius.lg))
            .background(OnvoColor.secondarySystemGroupedBackground)
            .padding(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        content = content,
    )
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OnvoColor.brand,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = OnvoFont.subheadline,
            color = OnvoColor.label,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
            color = OnvoColor.label,
        )
    }
}

@Composable
private fun LockedRow(
    icon: ImageVector,
    label: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OnvoColor.brand,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = OnvoFont.subheadline,
            color = OnvoColor.label,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = tr("inbox.senderInfo.hidden"),
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            modifier = Modifier.blur(6.dp),
        )
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = OnvoColor.secondaryLabel,
            modifier = Modifier.size(14.dp),
        )
    }
}

private fun formatCoord(value: Double): String {
    val scaled = (abs(value) * 10_000.0).roundToLong()
    val whole = scaled / 10_000L
    val frac = (scaled % 10_000L).toString().padStart(4, '0')
    val sign = if (value < 0.0) "-" else ""
    return "$sign$whole.$frac"
}
