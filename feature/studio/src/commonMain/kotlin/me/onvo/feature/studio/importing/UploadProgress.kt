package me.onvo.feature.studio.importing

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUpload.Phase
import me.onvo.upload.UploadRest

private val stepKeys = listOf("studio.upload.step.prepare", "studio.upload.step.send", "studio.upload.step.verify")

private val Phase.stage: Int
    get() =
        when (this) {
            is Phase.Sending -> 1
            Phase.Verifying, is Phase.Done -> 2
            else -> 0
        }

private fun Phase.part(index: Int): Float = when {
    index != stage -> if (index < stage) 1f else 0f
    this is Phase.Preparing -> part
    this is Phase.Sending -> part
    this == Phase.Verifying || this is Phase.Done -> 1f
    else -> 0f
}

internal fun percent(part: Float): String = OnvoFormat.leftToRight("${(part * 100).toInt()}%")

/** How far an upload is, in the three steps that it takes. */
@Composable
internal fun UploadProgress(
    upload: GameUpload,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val phase = upload.phase
    val rest = upload.rest
    val hasFailed = phase is Phase.Failed
    val title =
        when {
            rest != null -> tr("studio.upload.paused")
            phase == Phase.Creating -> tr("studio.new.creating")
            phase is Phase.Sending -> tr("studio.upload.sending", "percent" to percent(phase.part))
            phase == Phase.Verifying || phase is Phase.Done -> tr("studio.upload.verifying")
            phase == Phase.Stopped -> tr("studio.android.upload.stopped")
            hasFailed -> tr("studio.android.upload.failed")
            else -> tr("studio.upload.preparing")
        }
    val note =
        when {
            rest == UploadRest.Offline -> tr("studio.upload.paused.offline")
            rest == UploadRest.Unavailable -> tr("studio.upload.paused.unavailable")
            phase == Phase.Stopped -> tr("studio.android.upload.stopped.body")
            phase is Phase.Failed -> tr(phase.textKey, "size" to limitText())
            else -> tr("studio.android.upload.leave")
        }
    // The number changes too often to be read out. This says when something else happens.
    val spoken = if (phase is Phase.Sending && rest == null) tr("studio.upload.step.send") else title
    Column(modifier.fillMaxWidth().padding(OnvoSpacing.xl), Arrangement.spacedBy(OnvoSpacing.xl)) {
        Column(
            Modifier.clearAndSetSemantics {
                contentDescription = "$spoken, ${upload.title}"
                liveRegion = LiveRegionMode.Polite
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                when {
                    hasFailed -> Icon(OnvoIcon.Alert, null, tint = colors.danger)
                    rest == UploadRest.Offline -> Icon(OnvoIcon.Offline, null, tint = colors.warning)
                    rest != null || phase == Phase.Stopped ->
                        Icon(
                            OnvoIcon.Pause,
                            null,
                            tint =
                                if (rest !=
                                    null
                                ) {
                                    colors.warning
                                } else {
                                    colors.textSecondary
                                },
                        )
                    phase !is Phase.Sending -> Spinner(color = colors.accent)
                }
                Text(title, style = OnvoTheme.type.title.tabular(), color = colors.text)
            }
            Text(
                upload.title + " · " + upload.game.fileName,
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        if (phase != Phase.Stopped && !hasFailed) Steps(phase, isResting = rest != null, upload.progress)
        Text(note, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = OnvoTheme.type.meta, color = colors.textSecondary)
    }
}

@Composable
private fun Steps(
    phase: Phase,
    isResting: Boolean,
    progress: Float,
) {
    val colors = OnvoTheme.colors
    Column(
        Modifier.clearAndSetSemantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { index ->
                // Nobody knows how long the check takes, so its bar only shows that it goes on.
                val isOpenEnded = index == 2 && phase == Phase.Verifying && !isResting && !LocalReduceMotion.current
                val glow =
                    if (isOpenEnded) {
                        rememberInfiniteTransition(label = "check")
                            .animateFloat(
                                1f,
                                0.45f,
                                infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
                                label = "glow",
                            )
                    } else {
                        null
                    }
                val part by animateFloatAsState(phase.part(index), OnvoMotion.control(), label = "part")
                val fill = if (isResting) colors.textTertiary else colors.accent
                Box(
                    Modifier.weight(1f).height(6.dp).clip(OnvoShape.pill).background(colors.fillPressed).drawBehind {
                        val width = size.width * part.coerceIn(0f, 1f)
                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                        drawRect(fill, Offset(x, 0f), Size(width, size.height), alpha = glow?.value ?: 1f)
                    },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            stepKeys.forEachIndexed { index, key ->
                Text(
                    tr(key),
                    Modifier.weight(1f),
                    style = OnvoTheme.type.caption,
                    color = if (index == phase.stage) colors.text else colors.textTertiary,
                )
            }
        }
    }
}
