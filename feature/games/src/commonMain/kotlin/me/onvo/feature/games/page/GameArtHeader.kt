package me.onvo.feature.games.page

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.media.CoverPlaceholder
import me.onvo.design.media.ImageAbsence
import me.onvo.design.media.MediaViewerState
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.navigation.coverDestination
import me.onvo.shared.cards.game.GameWords

/**
 * The art at the top of the page, from edge to edge and under the status bar. It melts into the
 * page, moves slower than the page and leaves the bar its place.
 */
@Composable
internal fun GameArtHeader(
    game: Game,
    height: Dp,
    scrolled: () -> Float,
    viewer: MediaViewerState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCalm = OnvoTheme.motion.isReduced
    Box(modifier.fillMaxWidth().height(height).clipToBounds()) {
        Box(
            Modifier
                .fillMaxSize()
                .coverDestination()
                .graphicsLayer { if (!isCalm) translationY = scrolled() * PARALLAX }
                .mediaViewerSource(viewer, game.cover.orEmpty())
                .clickable(
                    remember { MutableInteractionSource() },
                    indication = null,
                    enabled = game.cover != null,
                    onClickLabel = PageWords.screenshot(0, game),
                    onClick = onOpen,
                ),
        ) {
            RemoteImage(game.cover, GameWords.title(game), Modifier.fillMaxSize(), isCritical = true) { absence ->
                CoverPlaceholder(game.title, showsInitial = absence == ImageAbsence.Missing)
            }
        }
        // White icons and the clock stay readable on a bright sky.
        Spacer(Modifier.fillMaxWidth().height(min(height / 2, 132.dp)).background(Shade))
        Spacer(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(height * MELT)
                .background(OnvoGradient.artTo(OnvoTheme.colors.canvas)),
        )
    }
}

/** On a wide window the cover stands beside the words, and a soft copy of it fills the page behind both. */
@Composable
internal fun GameArtBackdrop(
    game: Game,
    modifier: Modifier = Modifier,
) {
    val canvas = OnvoTheme.colors.canvas
    Box(modifier.clipToBounds()) {
        CoverBackdrop(game.cover, game.title, Modifier.fillMaxSize(), blur = 48.dp, shade = 0f)
        Spacer(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to canvas.copy(alpha = 0.45f),
                    0.55f to canvas.copy(alpha = 0.72f),
                    1f to canvas,
                ),
            ),
        )
    }
}

private const val PARALLAX = 0.35f
private const val MELT = 0.42f
private val Shade = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent)
