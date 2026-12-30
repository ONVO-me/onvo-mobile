package me.onvo.design.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * A page with glass over it. What the glass shows is marked with [glassSource]:
 *
 * ```kotlin
 * GlassScene {
 *     LazyColumn(Modifier.glassSource()) { … }
 *     IconButton(OnvoIcon.Search, label, onClick, Modifier.align(Alignment.TopEnd), surface = IconButtonSurface.Glass)
 * }
 * ```
 *
 * Scenes can be nested: glass always shows the source of the scene it is in. Glass without a source, or
 * inside of its own source, draws a translucent surface instead of blurring. Do not mark a page of a
 * WebView or a SurfaceView as a source, their pixels cannot be recorded.
 *
 * @param occluded when `true`, releases offscreen GPU backdrop & source layers so full-screen
 *   overlays (such as gameplay) reclaim VRAM, recreating them transparently on the next draw.
 */
@Composable
fun GlassScene(
    modifier: Modifier = Modifier,
    occluded: Boolean = false,
    content: @Composable GlassSceneScope.() -> Unit,
) {
    val state = remember { GlassState() }
    state.isOccluded = occluded
    LaunchedEffect(state, occluded) {
        if (occluded) state.releaseLayers()
    }
    CompositionLocalProvider(LocalGlassState provides state) {
        Box(modifier) { GlassSceneScope(this).content() }
    }
}

@Immutable
class GlassSceneScope internal constructor(
    box: BoxScope,
) : BoxScope by box

internal val LocalGlassState = compositionLocalOf<GlassState?> { null }
