package me.onvo.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import me.onvo.domain.play.PlayStage
import me.onvo.navigation.PlayerOrigins

/** Moves the player between the whole screen and the cover or capsule it belongs to. */
@Stable
internal class PlayerMotion(
    private val origins: PlayerOrigins,
) {
    /** 0 is full screen, 1 is on the cover or the capsule. */
    private val progress = Animatable(1f)
    private var drag by mutableFloatStateOf(0f)
    var target by mutableStateOf(Rect.Zero)
        private set

    /** Out of sight. The page then waits at its host. */
    var isParked by mutableStateOf(true)
        private set

    private var stage = PlayStage.None
    private var key: Any? = null

    val shown: Float get() = max(progress.value, drag)

    /**
     * Follows the stage of the running game. It returns when everything stands still.
     *
     * @param isStarted the game ran before this screen was there, after a rotation for example.
     * @return true when the game is closed and may leave the screen.
     */
    suspend fun follow(
        key: Any?,
        game: String?,
        stage: PlayStage,
        isStarted: Boolean,
        screen: Size,
        isMirrored: Boolean,
        density: Density,
        spec: FiniteAnimationSpec<Float>,
    ): Boolean {
        val isNew = key != this.key
        val old = if (isNew) PlayStage.None else this.stage
        this.key = key
        this.stage = stage
        val capsule = capsule(screen, isMirrored, density)
        val cover = game?.let { origins.cover(it, screen) }
        when (stage) {
            PlayStage.FullScreen -> {
                if (isNew) {
                    drag = 0f
                    progress.snapTo(if (isStarted) 0f else 1f)
                }
                if (progress.value > 0f) target = if (old == PlayStage.Minimized) capsule else cover ?: middle(screen)
                isParked = false
                progress.animateTo(0f, spec)
            }
            PlayStage.Minimized -> {
                if (!isParked) {
                    target = capsule
                    leave(spec)
                }
                isParked = true
            }
            PlayStage.None -> {
                if (!isParked) {
                    target = cover ?: middle(screen)
                    leave(spec)
                }
                isParked = true
                this.key = null
                return true
            }
        }
        return false
    }

    private suspend fun leave(spec: FiniteAnimationSpec<Float>) {
        // The drag hands its position over, so the picture does not jump back first.
        progress.snapTo(shown)
        drag = 0f
        progress.animateTo(1f, spec)
    }

    fun dragged(
        distance: Float,
        height: Float,
        screen: Size,
        isMirrored: Boolean,
        density: Density,
    ) {
        if (drag == 0f) target = capsule(screen, isMirrored, density)
        drag = DismissDrag.progress(distance, height)
    }

    /** Lets the player fall back into place. */
    suspend fun release(spec: FiniteAnimationSpec<Float>) {
        if (drag == 0f) return
        progress.snapTo(shown)
        drag = 0f
        progress.animateTo(0f, spec)
    }

    /** The capsule only appears together with the way into it, so the first time there is an estimate. */
    private fun capsule(
        screen: Size,
        isMirrored: Boolean,
        density: Density,
    ): Rect {
        val seen = origins.capsule
        // The screen may have been turned since.
        if (seen != null && seen.left >= 0 && seen.top >= 0 && seen.right <= screen.width && seen.bottom <= screen.height) return seen
        return with(density) {
            val side = 40.dp.toPx()
            val margin = 24.dp.toPx()
            val left = if (isMirrored) screen.width - margin - side else margin
            Rect(Offset(left, screen.height - 140.dp.toPx()), Size(side, side))
        }
    }

    /** Without a cover on the screen the player rises from, and sinks to, the lower middle. */
    private fun middle(screen: Size): Rect {
        val side = screen.width * 0.5f
        return Rect(Offset((screen.width - side) / 2, screen.height * 0.72f), Size(side, side))
    }
}

/**
 * Shows the content through a window that moves between the whole screen and a cover. The content
 * is only transformed, never laid out again, so the game keeps its size.
 */
internal fun Modifier.morphing(
    motion: PlayerMotion,
    isReduced: Boolean,
): Modifier = graphicsLayer {
    val shown = motion.shown
    alpha =
        when {
            isReduced -> 1 - shown
            // Fades on the last stretch, where the real cover takes over.
            shown > 0.85f -> ((1 - shown) / 0.15f).coerceIn(0f, 1f)
            else -> 1f
        }
    // Nothing costs the running game a pass per frame.
    if (isReduced || shown <= 0f) return@graphicsLayer
    val morph = PlayerMorph(shown, size, motion.target, targetRadius = 14.dp.toPx(), screenRadius = 44.dp.toPx())
    val frame = morph.frame
    scaleX = morph.scale
    scaleY = morph.scale
    translationX = frame.center.x - size.width / 2
    translationY = frame.center.y - size.height / 2
    shape = WindowShape(Size(frame.width / morph.scale, frame.height / morph.scale), morph.radius / morph.scale)
    clip = true
}

private data class WindowShape(
    val window: Size,
    val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val left = (size.width - window.width) / 2
        val top = (size.height - window.height) / 2
        return Outline.Rounded(RoundRect(Rect(Offset(left, top), window), CornerRadius(radius)))
    }
}
