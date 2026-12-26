package me.onvo.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Where the game and its controls sit on the screen. The numbers are the browser player's:
 * games place their own buttons right below the bar and in the bottom corners.
 *
 * Everything is in dp, which a page calls CSS pixels, and physical: the origin is the top left
 * corner in every language. The game is never mirrored.
 */
data class PlayerGeometry(
    val size: Size,
    val safeArea: Insets,
    val layout: Layout = Layout.Immersive,
) {
    data class Insets(
        val top: Float = 0f,
        val left: Float = 0f,
        val bottom: Float = 0f,
        val right: Float = 0f,
    )

    /** How a game wants to share the screen with the controls. */
    enum class Layout { Immersive, Standard, Portrait, Minimal }

    /** What a game is told: its size and what covers it. */
    data class Viewport(
        val width: Float,
        val height: Float,
        val insets: Insets,
        val layout: Layout,
        val isCollapsed: Boolean,
    )

    /** Distance of the controls to the edges. */
    val gutter: Float
        get() =
            when {
                size.width <= 365 -> 6f
                size.width <= 680 || size.height <= 520 -> 10f
                else -> 16f
            }

    /** The sheet stands beside the game instead of in front of it. */
    val usesSidePanel: Boolean get() = size.width >= 700 || size.height < SHORT

    /** A phone in landscape. */
    val isShort: Boolean get() = size.height < SHORT

    val isWide: Boolean get() = size.width >= 700

    /** The two groups of controls live inside this strip. */
    val bar: Rect
        get() {
            val left = max(gutter, safeArea.left)
            val right = max(gutter, safeArea.right)
            val top = max(gutter, safeArea.top)
            return Rect(left, top, max(left, size.width - right), top + BAR_HEIGHT)
        }

    /** First line under the bar: messages, and the game itself in layouts with a bar of their own. */
    val rail: Float get() = bar.bottom + gutter

    private val isFullBleed get() = layout == Layout.Immersive || layout == Layout.Minimal

    val game: Rect
        get() =
            when (layout) {
                Layout.Immersive, Layout.Minimal -> Rect(Offset.Zero, size)
                Layout.Standard -> Rect(0f, min(rail, size.height), size.width, size.height)
                Layout.Portrait -> {
                    val width = min(size.width, max(320f, size.height * 0.64f))
                    val left = (size.width - width) / 2
                    Rect(left, min(rail, size.height), left + width, size.height)
                }
            }

    /**
     * What the game is told. The top inset stays the same while the controls are tucked away, so
     * the game's own interface does not jump.
     */
    fun viewport(isCollapsed: Boolean): Viewport {
        val frame = game
        val covered = max(safeArea.top, bar.bottom + if (isFullBleed) BAR_CLEARANCE else 0f)
        return Viewport(
            width = frame.width,
            height = frame.height,
            insets =
                Insets(
                    top = inset(covered - frame.top),
                    right = inset(frame.right - (size.width - safeArea.right)),
                    bottom = inset(frame.bottom - (size.height - safeArea.bottom)),
                    left = inset(safeArea.left - frame.left),
                ),
            layout = layout,
            isCollapsed = isCollapsed,
        )
    }

    /** The newest messages: above the joystick and buttons that games keep at the bottom. */
    val floatingChat: Rect
        get() {
            val isPhone = size.width <= 680
            val covered =
                when {
                    isShort -> size.height * 0.42f
                    isPhone -> max(safeArea.bottom + 198, size.height * 0.28f)
                    else -> max(safeArea.bottom + 140, size.height * 0.23f)
                }
            val side = max(gutter, max(safeArea.left, safeArea.right))
            return Rect(side, min(rail, size.height - covered), size.width - side, size.height - covered)
        }

    /** The lines stay on one side, so that the middle of the game is free. */
    val floatingWidth: Float get() = if (size.width <= 680) size.width * 0.74f else min(340f, size.width * 0.65f)

    /** Center of the one round button in a corner. */
    fun center(corner: PlayerCorner): Offset {
        val half = SMALL_CONTROL / 2
        val bottom = size.height - max(gutter, safeArea.bottom) - half
        return Offset(
            x = if (corner.isLeft) bar.left + half else bar.right - half,
            y = if (corner.isTop) bar.center.y else bottom,
        )
    }

    /** The corner a dragged button flies to. [point] is where the throw would end. */
    fun corner(point: Offset): PlayerCorner {
        val isLeft = point.x < size.width / 2
        return if (point.y < size.height / 2) {
            if (isLeft) PlayerCorner.TopLeft else PlayerCorner.TopRight
        } else {
            if (isLeft) PlayerCorner.BottomLeft else PlayerCorner.BottomRight
        }
    }

    companion object {
        const val BAR_HEIGHT = 46f
        const val SMALL_CONTROL = 48f

        /** Space a full-screen game keeps free under the bar. */
        private const val BAR_CLEARANCE = 8f
        private const val SHORT = 510f

        private fun inset(value: Float): Float = max(0f, ceil(value))
    }
}

/** Corners are physical: the button stays where the finger left it, in every language. */
enum class PlayerCorner {
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
    ;

    val isLeft: Boolean get() = this == TopLeft || this == BottomLeft
    val isTop: Boolean get() = this == TopLeft || this == TopRight

    /** For the TalkBack action that replaces dragging. */
    val opposite: PlayerCorner
        get() =
            when (this) {
                TopLeft -> TopRight
                TopRight -> TopLeft
                BottomLeft -> BottomRight
                BottomRight -> BottomLeft
            }

    companion object {
        fun named(name: String?): PlayerCorner = entries.firstOrNull { it.name == name } ?: TopLeft
    }
}

/** The picture of the player shrinking into a cover or the capsule and growing back. */
data class PlayerMorph(
    /** 0 is full screen, 1 sits on the target. */
    val progress: Float,
    val screen: Size,
    val target: Rect,
    /** Corner radius on the target, and of the screen while the player is dragged. */
    val targetRadius: Float = 14f,
    val screenRadius: Float = 44f,
) {
    /** The visible window of the player on the screen. */
    val frame: Rect
        get() {
            val left = target.left * progress
            val top = target.top * progress
            return Rect(
                left = left,
                top = top,
                right = left + screen.width + (target.width - screen.width) * progress,
                bottom = top + screen.height + (target.height - screen.height) * progress,
            )
        }

    /** The content keeps its proportions and fills the window. */
    val scale: Float
        get() {
            if (screen.width <= 0 || screen.height <= 0) return 1f
            return max(0.01f, max(frame.width / screen.width, frame.height / screen.height))
        }

    val radius: Float
        get() {
            if (progress == 0f) return 0f
            // Rounds quickly at the start, so the player reads as a card as soon as it moves.
            val lifted = min(1f, progress * 8)
            return screenRadius * lifted * (1 - progress) + targetRadius * progress
        }
}

/** When a drag on the top controls puts the player away. */
object DismissDrag {
    /** Pulling this far shrinks the player as much as a drag can. */
    private const val REACH = 520f

    /** A drag never finishes the whole way by itself, so letting go still means something. */
    private const val LIMIT = 0.45f

    fun progress(
        translation: Float,
        height: Float,
    ): Float {
        if (translation <= 0) return 0f
        val share = min(1f, translation / min(REACH, max(1f, height)))
        return LIMIT * (1 - (1 - share).pow(2))
    }

    /** @param predicted where the throw would end. */
    fun minimizes(
        translation: Float,
        predicted: Float,
    ): Boolean = translation > 24 && (translation > 140 || predicted > 320)
}
