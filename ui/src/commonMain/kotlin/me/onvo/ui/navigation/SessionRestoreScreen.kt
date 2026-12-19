package me.onvo.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.ui.common.OnvoBackdrop
import me.onvo.ui.common.OnvoWordmark
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

/** Shown only when session restoration fails after the launch splash settles. */
@Composable
internal fun SessionRestoreScreen(
    failed: Boolean,
    onRetry: () -> Unit,
) {
    val errorTitle = tr("error.title")
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        OnvoBackdrop(modifier = Modifier.fillMaxSize())
        Column(
            modifier =
                Modifier
                    .padding(OnvoSpacing.xxl)
                    .semantics {
                        stateDescription = errorTitle
                        liveRegion = LiveRegionMode.Polite
                    },
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnvoWordmark(
                tint = OnvoColor.label,
                modifier = Modifier.height(54.dp),
            )
            if (failed) {
                Text(
                    text = tr("toast.networkError"),
                    style = OnvoFont.subheadline,
                    color = OnvoColor.secondaryLabel,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 320.dp),
                )
                TextButton(onClick = onRetry) {
                    Text(
                        text = tr("common.retry"),
                        style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.brand,
                    )
                }
            } else {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = OnvoColor.secondaryLabel,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}
