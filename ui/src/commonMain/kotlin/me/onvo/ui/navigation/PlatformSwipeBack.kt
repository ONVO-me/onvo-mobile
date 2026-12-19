package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Platform-appropriate interactive edge swipe-back gesture for Navigation 3 stacks.
 *
 * - **iOS**: interactive leading-edge pan gesture (RTL-aware, 28 dp edge strip) with horizontal
 *   follow-through and spring-back on cancel, matching UIKit's `interactivePopGestureRecognizer`.
 * - **Android**: no-op because Nav3 `NavDisplay` handles system predictive-back gestures natively.
 * - **Desktop**: no-op.
 */
@Composable
expect fun Modifier.platformEdgeSwipeBack(
    enabled: Boolean,
    onSwipeBack: () -> Unit,
): Modifier
