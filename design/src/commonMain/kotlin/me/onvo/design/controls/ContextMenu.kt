package me.onvo.design.controls

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import me.onvo.design.haptics.rememberHaptics

/**
 * Opens [items] with a long press, at the place of the finger. A tap still belongs to the content.
 * TalkBack offers the same entries as actions of the item. An empty list turns it off.
 */
@Composable
fun Modifier.contextMenu(
    items: List<MenuEntry>,
    header: String? = null,
    onOpen: () -> Unit = {},
): Modifier {
    if (items.isEmpty()) return this
    val haptics = rememberHaptics()
    val opened by rememberUpdatedState(onOpen)
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    anchor?.let { place -> MenuOverlay({ place }, { anchor = null }, items, header) }
    return onGloballyPositioned { bounds = it.boundsInRoot() }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!isHeld(down)) return@awaitEachGesture
                haptics.thud()
                anchor = Rect(bounds.topLeft + down.position, Size.Zero)
                opened()
                // The rest of this touch must not become a tap on the content.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }.semantics {
            customActions =
                items.filter { it.isEnabled }.map { item ->
                    CustomAccessibilityAction(item.title) {
                        item.onClick()
                        true
                    }
                }
        }
}

/**
 * Waits until the finger has stayed for the time of a long press. The button inside takes the start of
 * the touch for itself, so only a real movement or a scroll ends the wait.
 */
private suspend fun AwaitPointerEventScope.isHeld(down: PointerInputChange): Boolean = try {
    withTimeout(viewConfiguration.longPressTimeoutMillis) {
        var isWaiting = true
        while (isWaiting) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val change = event.changes.firstOrNull { it.id == down.id }
            isWaiting = change != null &&
                !change.changedToUpIgnoreConsumed() &&
                !(change.isConsumed && change.positionChangedIgnoreConsumed()) &&
                (change.position - down.position).getDistance() < viewConfiguration.touchSlop
        }
        false
    }
} catch (_: PointerEventTimeoutCancellationException) {
    true
}
