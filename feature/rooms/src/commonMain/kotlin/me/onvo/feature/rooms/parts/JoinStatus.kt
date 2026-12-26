package me.onvo.feature.rooms.parts

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.CappedText
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.play.RoomEntryStatus

/** What the room service is doing with a request. Closing the sheet does not end it. */
@Composable
fun JoinStatus(
    status: RoomEntryStatus,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title =
        when (status) {
            is RoomEntryStatus.AwaitingApproval -> tr("player.wait.approval")
            RoomEntryStatus.AwaitingCapacity -> tr("player.wait.capacity")
            is RoomEntryStatus.Queued -> tr("player.wait.queue", "position" to status.position)
            is RoomEntryStatus.Entering -> tr(if (status.creating) "player.wait.creating" else "player.wait.joining")
            else -> tr("player.wait.joining")
        }
    val detail =
        when (status) {
            is RoomEntryStatus.AwaitingApproval -> tr("player.wait.approvalBody")
            RoomEntryStatus.AwaitingCapacity -> tr("player.wait.capacityBody")
            is RoomEntryStatus.Queued -> tr("player.wait.queueBody")
            else -> null
        }
    Card(modifier, spacing = OnvoSpacing.lg, isRaised = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp), Alignment.Center) {
                when (status) {
                    is RoomEntryStatus.AwaitingApproval -> WaitRing(status.until)
                    is RoomEntryStatus.Queued -> Icon(OnvoIcon.Hourglass, null, size = 24.dp, tint = OnvoTheme.colors.accent)
                    else -> Spinner(size = 32.dp)
                }
            }
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(3.dp),
            ) {
                Text(title, style = OnvoTheme.type.headline)
                if (detail != null) Text(detail, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
        }
        OnvoButton(tr("player.wait.cancel"), onCancel, kind = ButtonKind.Secondary, fullWidth = true)
    }
}

/** The minute in which somebody inside has to answer. */
@Composable
private fun WaitRing(until: Instant) {
    val left = rememberTimeLeft(until)
    val part by animateFloatAsState((left / ANSWER).toFloat().coerceIn(0f, 1f), tween(1_000, easing = LinearEasing))
    val track = OnvoTheme.colors.fillPressed
    val ring = OnvoTheme.colors.ring
    Canvas(Modifier.fillMaxSize()) {
        val line = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        val inset = line.width / 2
        val box =
            androidx.compose.ui.geometry
                .Size(size.width - line.width, size.height - line.width)
        val start =
            androidx.compose.ui.geometry
                .Offset(inset, inset)
        drawArc(track, 0f, 360f, false, start, box, style = line)
        drawArc(ring, -90f, 360f * part, false, start, box, style = line)
    }
    CappedText(1f) { Countdown(left) }
}

/** "0:42", which TalkBack does not read out every second. */
@Composable
fun Countdown(
    left: Duration,
    modifier: Modifier = Modifier,
) = Label(OnvoFormat.duration(left), modifier.clearAndSetSemantics {}, OnvoTheme.type.label.tabular())

/** Counts down in whole seconds and stops at zero. */
@Composable
fun rememberTimeLeft(until: Instant): Duration {
    var left by remember(until) { mutableStateOf(timeTo(until)) }
    LaunchedEffect(until) {
        while (left > Duration.ZERO) {
            // Wakes when the shown second is over.
            delay((until - Clock.System.now()).inWholeMilliseconds.mod(1000L).milliseconds + 20.milliseconds)
            left = timeTo(until)
        }
    }
    return left
}

private fun timeTo(until: Instant): Duration {
    val exact = until - Clock.System.now()
    // Rounded up, so that it shows 0:00 only when the time is over.
    return ((exact.inWholeMilliseconds + 999) / 1000).coerceAtLeast(0).seconds
}

private val ANSWER = 60.seconds
