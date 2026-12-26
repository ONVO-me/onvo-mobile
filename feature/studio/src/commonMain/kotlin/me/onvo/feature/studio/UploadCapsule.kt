package me.onvo.feature.studio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.studio.importing.limitText
import me.onvo.feature.studio.importing.percent
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUpload.Phase
import me.onvo.upload.UploadRest

/** The upload that goes on while its sheet is closed. */
@Composable
internal fun UploadCapsule(
    upload: GameUpload,
    onOpen: () -> Unit,
    /** Plays the version that has just arrived. */
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val phase = upload.phase
    val rest = upload.rest
    val isWaiting = rest != null || phase == Phase.Stopped
    val title =
        when {
            phase is Phase.Done -> tr("studio.android.notice.done", "title" to upload.title)
            phase is Phase.Failed -> tr("studio.android.notice.failed", "title" to upload.title)
            isWaiting -> tr("studio.android.capsule.waiting", "title" to upload.title)
            else -> tr("studio.android.capsule.sending", "title" to upload.title)
        }
    val detail =
        when {
            phase is Phase.Done -> tr("studio.android.notice.done.body", "version" to phase.version)
            phase is Phase.Failed -> tr(phase.textKey, "size" to limitText())
            rest == UploadRest.Offline -> tr("studio.upload.paused.offline")
            rest == UploadRest.Unavailable -> tr("studio.upload.paused.unavailable")
            phase == Phase.Stopped -> tr("studio.android.upload.goOn")
            phase is Phase.Sending -> percent(phase.part)
            phase == Phase.Verifying -> tr("studio.upload.verifying")
            else -> tr("studio.upload.preparing")
        }
    val progress by animateFloatAsState(upload.progress, OnvoMotion.control(), label = "progress")
    val fill = colors.accentSoft
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen)
            .cardSurface(OnvoShape.xxl)
            .clip(OnvoShape.xxl)
            .drawBehind {
                if (!upload.isRunning) return@drawBehind
                val width = size.width * progress
                drawRect(fill, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 0f), Size(width, size.height))
            }.semantics(mergeDescendants = true) {}
            .padding(OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        when {
            phase is Phase.Done -> Icon(OnvoIcon.CheckCircle, null, tint = colors.accent)
            phase is Phase.Failed -> Icon(OnvoIcon.Alert, null, tint = colors.danger)
            isWaiting -> Icon(OnvoIcon.Pause, null, tint = colors.warning)
            else -> Spinner(color = colors.accent)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Text(title, style = OnvoTheme.type.label, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = OnvoTheme.type.meta, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (phase is Phase.Done) {
            OnvoButton(tr("games.play.short"), { onPlay(phase.version) }, size = ButtonSize.Small)
        } else {
            Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
        }
    }
}
