package me.onvo.feature.stories.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import me.onvo.design.theme.OnvoMotion

/**
 * Everything that moves in the viewer. All values are read while drawing, so a finger never
 * composes anything.
 */
@Stable
internal class StoryMotion(
    private val scope: CoroutineScope,
    val isReduced: Boolean,
    private val door: StoryDoor,
    startsOpen: Boolean = false,
) {
    /** From 0, out of sight or inside of the ring, to 1. */
    private val opening = Animatable(if (startsOpen) 1f else 0f)
    private val sideways = Animatable(0f)
    private val down = Animatable(0f)
    private var work: Job? = null

    /** Whose card the finger moves. When somebody else is on screen, the way is over. */
    private var dragged: String? = null
    private var isCommitted = false

    /** A swipe goes on by itself. Touches wait for its end. */
    var isLeaving = false
        private set

    var isHeld by mutableStateOf(false)
    private var ring by mutableStateOf<Rect?>(null)

    val open: Float get() = opening.value

    /** The controls come last and go first. */
    val controls: Float get() = ((open - 0.5f) * 2f).coerceIn(0f, 1f)

    /** How far it is pulled towards closing, from 0 to 1. */
    fun pull(limit: Float): Float = (down.value / limit).coerceIn(0f, 1f)

    /** The way of the finger to the side, in pixels. */
    fun side(person: String): Float = if (dragged == person) sideways.value else 0f

    // Coming and going

    suspend fun enter(person: String?) {
        if (opening.value == 1f) return
        ring = person?.takeIf { !isReduced }?.let(door::ring)
        if (ring != null) door.guest = person
        opening.animateTo(1f, if (isReduced) OnvoMotion.fade() else OnvoMotion.layout())
        door.guest = null
    }

    suspend fun leave(person: String?) {
        work?.cancel()
        ring = person?.takeIf { !isReduced }?.let(door::ring)
        if (ring != null) door.guest = person
        try {
            opening.animateTo(0f, if (isReduced) OnvoMotion.fade() else tween(if (ring == null) 220 else 300, easing = FastOutSlowInEasing))
        } finally {
            door.guest = null
        }
    }

    // A finger

    fun dragTo(
        person: String,
        x: Float,
    ) {
        dragged = person
        move { sideways.snapTo(x) }
    }

    fun pullTo(y: Float) = move { down.snapTo(y) }

    fun release() = move {
        launch { sideways.animateTo(0f, OnvoMotion.control()) }
        launch { down.animateTo(0f, OnvoMotion.control()) }
    }

    /** Lets the card go on to [x] and then calls [arrived], which puts somebody else on screen. */
    fun commit(
        x: Float,
        velocity: Float,
        arrived: () -> Unit,
    ) {
        isLeaving = true
        move {
            try {
                if (!isReduced) sideways.animateTo(x, OnvoMotion.layout(), velocity)
                isCommitted = true
                arrived()
            } finally {
                isLeaving = false
            }
        }
    }

    /** True once after a swipe brought the next person all the way in. */
    fun takeCommit(): Boolean = isCommitted.also { isCommitted = false }

    private fun move(block: suspend CoroutineScope.() -> Unit) {
        work?.cancel()
        work = scope.launch { coroutineScope(block) }
    }

    // Drawing

    /**
     * Puts the card between its place on screen and the ring.
     *
     * @param card where the card lies in the window.
     */
    fun place(
        layer: GraphicsLayerScope,
        card: Rect,
        corner: Float,
        limit: Float,
        back: Float,
    ) = with(layer) {
        val t = open
        val pulled = pull(limit)
        val rest = (1f - pulled * 0.16f) * (1f - back * 0.08f)
        val ring = ring
        if (ring == null || card.isEmpty) {
            val away = if (isReduced) 0f else (1f - t) * (if (down.value > 0f) card.height else card.height * 0.16f)
            translationY = maxOf(down.value, down.value * 0.12f) + away
            scaleX = if (isReduced) rest else rest * lerp(0.94f, 1f, t)
            scaleY = scaleX
            alpha = if (down.value > 0f && !isReduced) 1f else t.coerceIn(0f, 1f)
            shape = CardShape(1f, corner)
        } else {
            val small = ring.width / card.width
            val way = ring.center - card.center
            val at = lerp(way, Offset(0f, maxOf(down.value, 0f)), t)
            translationX = at.x
            translationY = at.y
            scaleX = lerp(small, rest, t)
            scaleY = scaleX
            // The face of the ring takes over at the very end.
            alpha = (t * 6f).coerceIn(0f, 1f)
            shape = CardShape(t.coerceIn(0f, 1f), corner)
        }
        clip = true
    }
}

/** Between a circle in the middle of the card and the whole card. */
private data class CardShape(
    val open: Float,
    val corner: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val height = lerp(minOf(size.width, size.height), size.height, open)
        val top = (size.height - height) / 2
        val radius = lerp(size.width / 2, corner, open)
        return Outline.Rounded(
            RoundRect(0f, top, size.width, top + height, radius, radius),
        )
    }
}
