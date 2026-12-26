package me.onvo.feature.stories.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.delay
import me.onvo.design.controls.Spinner
import me.onvo.design.media.ImageAbsence
import me.onvo.design.media.RemoteImage

/** Behind a story without a picture, and until one is there. The same as the first background of the composer. */
internal val StoryInk: Brush =
    Brush.verticalGradient(
        0f to Color(0xFF2A2F24),
        0.55f to Color(0xFF151812),
        1f to Color(0xFF060705),
    )

/** Keeps white text readable on any picture. */
internal val StoryShadeTop: Brush = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.26f to Color.Transparent)
internal val StoryShadeBottom: Brush =
    Brush.verticalGradient(
        0.4f to Color.Transparent,
        0.73f to Color.Black.copy(alpha = 0.27f),
        1f to Color.Black.copy(alpha = 0.8f),
    )

/** Fills the card when little is lost, or when it is the art of a game, which has room around it. */
internal fun fillsCard(
    width: Int,
    height: Int,
    isArt: Boolean,
): Boolean = isArt || width <= 0 || height <= 0 || abs(width.toFloat() / height / (9f / 16f) - 1f) <= 0.12f

/**
 * The picture of a story: in full over a blurred copy of itself, unless it fills the card.
 *
 * @param attempt another number loads it once more.
 * @param onReady it can be seen, or there is none.
 */
@Composable
internal fun StoryArtwork(
    address: String?,
    isArt: Boolean,
    attempt: Int,
    onReady: () -> Unit,
    onFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ready by rememberUpdatedState(onReady)
    val fail by rememberUpdatedState(onFailure)
    Box(modifier.background(StoryInk).clipToBounds()) {
        if (address == null) {
            LaunchedEffect(Unit) { ready() }
            return@Box
        }
        key(address, attempt) {
            var fills by remember { mutableStateOf<Boolean?>(null) }
            if (fills == false) {
                RemoteImage(address, null, Modifier.fillMaxSize().blur(36.dp).alpha(0.6f), isCritical = true) {}
            }
            RemoteImage(
                url = address,
                label = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = if (fills == false) ContentScale.Fit else ContentScale.Crop,
                onLoaded = { width, height ->
                    fills = fillsCard(width, height, isArt)
                    ready()
                },
            ) { absence ->
                when (absence) {
                    ImageAbsence.Loading -> SlowSpinner()
                    ImageAbsence.Missing -> LaunchedEffect(Unit) { fail() }
                }
            }
        }
    }
}

/** Most pictures are there already, and a spinner for a moment is only noise. */
@Composable
private fun SlowSpinner() {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(350)
        isSlow = true
    }
    if (isSlow) Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner(size = 28.dp, color = Color.White) }
}
