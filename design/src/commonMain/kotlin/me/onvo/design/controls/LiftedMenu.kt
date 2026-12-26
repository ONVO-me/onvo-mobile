package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/** Which item of a list is lifted out of it for its menu. One for the whole list. */
@Stable
class LiftState internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var bounds by mutableStateOf(Rect.Zero)

    /** The key of the lifted item. */
    var key: Any? by mutableStateOf(null)
        private set

    /** The menu draws the item now, so the list leaves its place empty. */
    internal var isAway by mutableStateOf(false)

    fun lift(
        key: Any,
        bounds: Rect,
    ) {
        this.bounds = bounds
        this.key = key
    }

    internal fun landed(key: Any?) {
        isAway = false
        if (this.key == key) this.key = null
    }
}

@Composable
fun rememberLiftState(): LiftState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiftState(layer) }
}

/** The part of an item that rises above the page together with its menu. */
fun Modifier.liftable(
    state: LiftState,
    key: Any,
): Modifier = onGloballyPositioned {
    // The list can still move under an open menu, when something new arrives.
    if (state.key == key) state.bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
}.drawWithContent {
    if (state.key != key) {
        drawContent()
    } else {
        state.layer.record { this@drawWithContent.drawContent() }
        if (!state.isAway) drawLayer(state.layer)
    }
}

/**
 * The page goes dark, the item of [state] rises above it, and its menu opens below.
 *
 * Compose it while the menu is open. The menu closes first and then runs what was picked.
 *
 * @param alignsEnd the item stands at the end of the line, so the menu does too.
 * @param accessory something above the item, such as a row of reactions.
 */
@Composable
fun LiftedMenu(
    state: LiftState,
    items: List<MenuEntry>,
    onDismiss: () -> Unit,
    alignsEnd: Boolean = false,
    accessory: (@Composable () -> Unit)? = null,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    Overlay(OverlayLayer.Floating) { entry -> LiftedSurface(entry, state, items, { dismiss() }, alignsEnd, accessory) }
}

@Composable
private fun LiftedSurface(
    entry: OverlayEntry,
    state: LiftState,
    items: List<MenuEntry>,
    onDismiss: () -> Unit,
    alignsEnd: Boolean,
    accessory: (@Composable () -> Unit)?,
) {
    val reduceMotion = LocalReduceMotion.current
    val shown = remember { Animatable(0f) }
    val key = remember { state.key }
    LaunchedEffect(entry.isClosing) {
        if (!entry.isClosing) state.isAway = true
        shown.animateTo(if (entry.isClosing) 0f else 1f, if (reduceMotion) OnvoMotion.fade() else OnvoMotion.control())
        if (entry.isClosing) {
            state.landed(key)
            entry.onGone()
        }
    }
    SystemBack(enabled = !entry.isClosing, onProgress = {}, onCancel = {}, onBack = onDismiss)
    val close = tr("common.close")
    val shade = Color.Black.copy(alpha = if (OnvoTheme.colors.isDark) 0.6f else 0.34f)
    val safe = WindowInsets.safeDrawing
    var origin by remember { mutableStateOf(0) }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(shade, alpha = shown.value.coerceIn(0f, 1f)) }
            .then(
                if (entry.isClosing) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                        .semantics {
                            contentDescription = close
                            onClick {
                                onDismiss()
                                true
                            }
                        }
                },
            ).onGloballyPositioned { origin = it.positionInRoot().y.roundToInt() },
    ) {
        Layout(
            content = {
                Box(Modifier.grows(shown::value, reduceMotion, alignsEnd, 1f)) { accessory?.invoke() }
                MenuList(
                    items = items,
                    header = null,
                    onPick = { item ->
                        onDismiss()
                        item.onClick()
                    },
                    scroll = rememberScrollState(),
                    modifier = Modifier.grows(shown::value, reduceMotion, alignsEnd, 0f),
                )
                Spacer(Modifier.drawBehind { if (state.isAway) drawLayer(state.layer) })
            },
        ) { measurables, constraints ->
            val margin = 8.dp.roundToPx()
            val gap = 8.dp.roundToPx()
            val from = safe.getTop(this) + margin
            val to = constraints.maxHeight - safe.getBottom(this) - margin
            val wide = Constraints(maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0))
            val above = measurables[0].measure(wide)
            val room = (to - from - above.height - 2 * gap).coerceAtLeast(0)
            val menu = measurables[1].measure(wide.copy(maxHeight = room))
            val bounds = state.bounds
            val item = measurables[2].measure(Constraints.fixed(bounds.width.roundToInt(), bounds.height.roundToInt()))
            val top = bounds.top.roundToInt() - origin
            val place = LiftPlacement.of(top, item.height, above.height, menu.height, gap, from, to)
            val alignsRight = alignsEnd != (layoutDirection == LayoutDirection.Rtl)

            fun x(width: Int): Int {
                val wanted = if (alignsRight) bounds.right.roundToInt() - width else bounds.left.roundToInt()
                return wanted.coerceIn(margin, (constraints.maxWidth - margin - width).coerceAtLeast(margin))
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                val away = if (reduceMotion) 1f else shown.value
                val y = lerp(top.toFloat(), place.item.toFloat(), away).roundToInt()
                item.place(bounds.left.roundToInt(), y)
                above.place(x(above.width), place.accessory + y - place.item)
                menu.place(x(menu.width), place.menu + y - place.item)
            }
        }
    }
}

/** Grows out of the corner next to the lifted item. */
private fun Modifier.grows(
    shown: () -> Float,
    reduceMotion: Boolean,
    alignsEnd: Boolean,
    pivotY: Float,
): Modifier = composed {
    val alignsRight = alignsEnd != (LocalLayoutDirection.current == LayoutDirection.Rtl)
    graphicsLayer {
        alpha = (shown() * 1.6f).coerceIn(0f, 1f)
        if (!reduceMotion) {
            scaleX = 0.5f + 0.5f * shown()
            scaleY = 0.5f + 0.5f * shown()
        }
        transformOrigin = TransformOrigin(if (alignsRight) 1f else 0f, pivotY)
    }
}
