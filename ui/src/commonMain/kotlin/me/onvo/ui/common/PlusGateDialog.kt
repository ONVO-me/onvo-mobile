package me.onvo.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

/**
 * Shared Plus feature gate dialog via Nativra [AdaptiveAlertDialog]: explains why a feature
 * requires ONVO Plus and lets the user explicitly navigate to the native paywall.
 */
@Composable
fun PlusGateDialog(
    feature: String,
    onDismiss: () -> Unit,
    onViewPlans: () -> Unit,
) {
    AdaptiveAlertDialog(
        onConfirm = {
            onDismiss()
            onViewPlans()
        },
        onDismiss = onDismiss,
        confirmText = tr("premium.settings.viewPlans"),
        dismissText = tr("common.cancel"),
        title = tr("premium.requiredTitle"),
        text = tr("premium.requiredBody", "feature" to feature),
        iosConfirmButtonStyle = AlertDialogIosActionStyle.Default,
        iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        iosConfirmButtonIsPreferred = true,
    )
}

enum class ContentWarningReason {
    Harmful,
    Sensitive,
    Spoiler,
}

/**
 * Composes sensitive/harm-flagged content ONLY after the user explicitly taps to reveal,
 * preventing accidental exposure and wasted image loads while hidden.
 */
@Composable
fun ContentWarningGate(
    flagged: Boolean,
    reason: ContentWarningReason = ContentWarningReason.Harmful,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!flagged) {
        content()
        return
    }
    var revealed by rememberSaveable(flagged, reason) { mutableStateOf(false) }
    if (revealed) {
        content()
        return
    }

    val shape = RoundedCornerShape(OnvoRadius.lg)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(OnvoColor.tertiarySystemFill)
                .border(width = 1.dp, color = OnvoColor.separator, shape = shape)
                .clickable(role = Role.Button) { revealed = true }
                .padding(OnvoSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.VisibilityOff,
            contentDescription = null,
            tint = OnvoColor.secondaryLabel,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = tr("harm.title"),
                style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.label,
            )
            Text(
                text = tr("harm.show"),
                style = OnvoFont.caption1,
                color = OnvoColor.brand,
            )
        }
    }
}
