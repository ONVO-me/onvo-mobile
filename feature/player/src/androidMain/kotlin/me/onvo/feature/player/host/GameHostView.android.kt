package me.onvo.feature.player.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.widget.FrameLayout
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
actual fun GameHostView(
    host: GameHost,
    modifier: Modifier,
) {
    val game = host as? WebGameHost
    val nobody = remember { MutableStateFlow(false) }
    val isInteractiveState = (game?.isInteractive ?: nobody).collectAsStateWithLifecycle()
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    AndroidView(
        factory = ::GameStageView,
        modifier =
            modifier.layout { measurable, constraints ->
                // Read interactive & IME state inside the layout pass only, so toggling sheets or
                // panels never recomposes GameHostView, and closed-IME frames skip constraint churn.
                val covered = if (isInteractiveState.value) keyboard.getBottom(density) else 0
                val measureConstraints =
                    if (covered > 0) {
                        val height = (constraints.maxHeight - covered).coerceAtLeast(constraints.maxHeight / 4)
                        constraints.copy(minHeight = height, maxHeight = height)
                    } else {
                        constraints
                    }
                val placeable = measurable.measure(measureConstraints)
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            },
        onRelease = { it.host = null },
        update = { it.host = game },
    )
}

/**
 * Shows the web view of a running game. The view is borrowed: when the composition drops this
 * one, the game goes back to its host and keeps running.
 */
@SuppressLint("ViewConstructor")
internal class GameStageView(
    context: Context,
) : FrameLayout(context) {
    /** A restart for a new release brings a new host into the same view. */
    var host: WebGameHost? = null
        set(value) {
            if (field === value) return
            val old = field
            field = value
            if (!isAttachedToWindow) return
            old?.leave(this)
            value?.enter(this)
        }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        host?.enter(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        host?.leave(this)
    }
}
