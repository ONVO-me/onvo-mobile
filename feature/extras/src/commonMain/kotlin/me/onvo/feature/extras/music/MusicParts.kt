package me.onvo.feature.extras.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.shared.tools.catalog.CatalogRow

/** Opens an address outside of the app. Phones without a browser throw instead of saying no. */
internal fun UriHandler.openSafely(url: String): Boolean = try {
    openUri(url)
    true
} catch (_: IllegalArgumentException) {
    false
}

/** A song of the queue or of an artist. */
@Composable
internal fun TrackRow(
    track: Track,
    music: MusicState,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val action = if (isCurrent && music.isPlaying) "tools.music.pausePreview" else "tools.music.playPreview"
    CatalogRow(
        CatalogItem(track.id, track.title, CatalogKind.Song, artist = track.artist.ifBlank { null }, picture = track.artworkUrl),
        onClick,
        modifier,
        actionLabel = tr(action, "title" to track.title),
        isCurrent = isCurrent,
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (isCurrent) PlayingBars(music.isPlaying)
            trailing()
        }
    }
}

/** Three bars that dance while the song plays, and rest while it does not. */
@Composable
internal fun PlayingBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = OnvoTheme.colors.repost
    val time =
        if (isPlaying && !LocalReduceMotion.current) {
            rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart))
        } else {
            null
        }
    Canvas(modifier.size(48.dp)) {
        val width = 3.5f.dp.toPx()
        val gap = 2.5f.dp.toPx()
        val full = 16.dp.toPx()
        val left = center.x - (3 * width + 2 * gap) / 2
        for (bar in 0 until 3) {
            val swing =
                time?.let { 0.5f + 0.5f * sin((it.value * (bar + 1) + bar * 0.3f) * 2 * PI.toFloat()) }
                    ?: if (isPlaying) RESTING[bar] else 0f
            val height = width + (full - width) * swing
            val top = center.y + full / 2 - height
            drawRoundRect(color, Offset(left + bar * (width + gap), top), Size(width, height), CornerRadius(width / 2))
        }
    }
}

private val RESTING = listOf(0.5f, 1f, 0.7f)
