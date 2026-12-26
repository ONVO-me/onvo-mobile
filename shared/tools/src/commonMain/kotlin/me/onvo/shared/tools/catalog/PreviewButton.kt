package me.onvo.shared.tools.catalog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.Track
import me.onvo.platform.media.SoundPlayer

/** Plays half a minute of a song, with a ring that fills up around the button. */
@Composable
internal fun PreviewButton(
    track: Track,
    player: SoundPlayer,
) {
    val state by player.state.collectAsStateWithLifecycle()
    val position = player.position.collectAsStateWithLifecycle()
    val isMine = state.id == track.id
    val color = OnvoTheme.colors.ring
    Box(contentAlignment = Alignment.Center) {
        if (isMine && state.isLoading) {
            Spinner(Modifier.size(48.dp))
            return@Box
        }
        val hasFailed = isMine && state.hasFailed
        val icon =
            when {
                hasFailed -> OnvoIcon.Refresh
                isMine && state.isPlaying -> OnvoIcon.Pause
                else -> OnvoIcon.Play
            }
        val label =
            when {
                hasFailed -> tr("tools.music.failedRetry", "title" to track.title)
                isMine && state.isPlaying -> tr("tools.music.pausePreview", "title" to track.title)
                else -> tr("tools.music.playPreview", "title" to track.title)
            }
        IconButton(icon, label, { player.toggle(track.id, track.previewUrl) }, surface = IconButtonSurface.Fill)
        if (isMine && state.durationMs > 0) {
            Canvas(Modifier.size(44.dp)) {
                val width = 2.5f.dp.toPx()
                drawArc(
                    color,
                    -90f,
                    360f * (position.value.toFloat() / state.durationMs).coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    style = Stroke(width, cap = StrokeCap.Round),
                )
            }
        }
    }
}
