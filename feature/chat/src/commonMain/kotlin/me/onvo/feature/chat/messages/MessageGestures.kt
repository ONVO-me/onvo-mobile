package me.onvo.feature.chat.messages

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import me.onvo.design.haptics.rememberHaptics

/**
 * Holding a message opens its menu, and two quick taps give it a heart. Links and buttons inside
 * keep their own taps, but holding works on top of them too.
 */
@Composable
internal fun Modifier.messageGestures(
    onLongPress: (Rect) -> Unit,
    onDoubleTap: () -> Unit,
): Modifier {
    val held by rememberUpdatedState(onLongPress)
    val tappedTwice by rememberUpdatedState(onDoubleTap)
    val haptics by rememberUpdatedState(rememberHaptics())
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { place[0] = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val isHeld =
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                            if (!change.pressed) return@withTimeoutOrNull false
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull false
                        }
                    } == null
                if (!isHeld) return@awaitEachGesture
                val bounds = place[0]?.takeIf { it.isAttached }?.place() ?: return@awaitEachGesture
                haptics.thud()
                held(bounds)
                // The rest of this touch must not become a tap on a link or a button.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { tappedTwice() }) }
}

/** Also what is under the bars, which a clipped rectangle would leave out. */
private fun LayoutCoordinates.place() = Rect(positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))

internal fun Modifier.wrapToSide(isMine: Boolean): Modifier = wrapContentWidth(if (isMine) Alignment.End else Alignment.Start)
