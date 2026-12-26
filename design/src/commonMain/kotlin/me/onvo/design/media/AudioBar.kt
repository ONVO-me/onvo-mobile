package me.onvo.design.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * A voice note or another short sound: play, the waveform, and the time. It has no background, so
 * it fits into a bubble or a card.
 *
 * @param durationMs known from the message before the sound is loaded.
 * @param levels loudness from 0 to 1, as many as there are. Without them it shows a plain bar.
 * @param color of everything in it. On lemon use `onAction`.
 */
@Composable
fun AudioBar(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggle: () -> Unit,
    onSeek: (positionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    levels: List<Float> = emptyList(),
    isLoading: Boolean = false,
    color: Color = OnvoTheme.colors.text,
) {
    val name = tr("media.voiceNote")
    Row(
        modifier.semantics { contentDescription = name },
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLoading) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Spinner(color = color) }
        } else {
            IconButton(
                icon = if (isPlaying) OnvoIcon.Pause else OnvoIcon.Play,
                label = tr(if (isPlaying) "media.pause" else "media.play"),
                onClick = onToggle,
                isOn = true,
                tint = color,
            )
        }
        TimeBar(positionMs, durationMs, onSeek, color, Modifier.weight(1f), levels, showsRest = !isPlaying)
    }
}
